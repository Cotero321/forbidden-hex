"""Build an offline, developer-only selection board from the current library and a verified working pack."""

import argparse
import base64
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import particle_library as library


def read(path):
    return json.loads(path.read_bytes())


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def build_rows(root, pack, choices):
    catalog = read(root / 'tools/data/particle_library.json')
    manifest = read(pack / 'manifest.json')
    assets = root / 'src/main/resources/assets/forbidden_hex'
    expected = {path.relative_to(assets / 'textures').as_posix() for family in ('magic', 'particle')
                for path in (assets / 'textures' / family).rglob('*.png')}
    records = manifest['assets']
    if {row['texture_path'] for row in records} != expected or len(records) != len(expected) or not choices.keys() <= expected:
        raise ValueError('Working pack and current texture inventory differ')
    slots = library.slots(catalog['legacy_mote'])
    source_files = {path.relative_to(root).as_posix(): library.java(path.read_text(encoding='utf-8-sig'))
                    for path in sorted((root / 'src/main/java').rglob('*.java'))}
    spell_vfx = next(source for path, source in source_files.items() if path.endswith('/SpellVfx.java'))
    fields = {name: field for field, name in re.findall(r'ResourceLocation\s+(\w+)\s*=\s*tex\("(\w+)"\)', spell_vfx)}
    rows = []
    duplicates = defaultdict(list)
    for record in records:
        duplicates[record['rgba_sha256']].append(record['asset_id'])
    for record in records:
        name = record['texture_path']
        path = assets / 'textures' / name
        digest = sha(path)
        if digest != record['png_sha256'] or digest != sha(pack / record['png_copy']):
            raise ValueError(f'Stale texture: {name}')
        grade, reviewed, reason = choices.get(name, ['常规保留', digest, '静态总览未提为范本或列为缺陷；保持原用途，不代表实景验收。'])
        if reviewed != digest:
            raise ValueError(f'Review is for a different texture version: {name}')
        sprite = 'forbidden_hex:' + path.stem
        source = record['provenance']
        consumers = []
        if sprite in slots and name.startswith('particle/'):
            consumers.append('particles/spell_mote.json → SpellMoteParticle（按槽、染色与运动组合）')
            if path.stem.endswith('_orb'):
                consumers.append('SpellProjectileRenderer#orbTexture（直接拼文件名）')
            if path.stem == 'spell_mote_white':
                consumers.append('particles/photon.json')
        if path.stem in fields:
            field = fields[path.stem]
            consumers.append(f'SpellVfx.{field}（资源绑定，不能单独证明已绘制）')
            consumers.extend(key for key, text in source_files.items() if re.search(r'\bSpellVfx\.' + field + r'\b', text))
        if name == 'magic/rework/ward_impact.png':
            consumers.append('ReworkWardVisuals#paint（每次命中独立选帧）')
        rows.append(dict(kind='贴图', id=record['asset_id'], grade=grade, reason=reason, sha256=digest,
                         path=path.relative_to(root).as_posix(), size=record['size'], source=source,
                         consumers=consumers, working_copy=record['working_copy'], slot=slots.index(sprite) if name.startswith('particle/') and sprite in slots else None,
                         equal_rgba=[other for other in duplicates[record['rgba_sha256']] if other != record['asset_id']],
                         preview='data:image/png;base64,' + base64.b64encode(path.read_bytes()).decode()))
    for card in catalog['effects']:
        rows.append(dict(kind='效果', grade='待证', reason='有真实调用卡；尚缺能对上当前版本与该事件的起始、峰值、退场画面。',
                         **card, bindings=catalog['bindings'][card['id']]))
    for recipe in read(root / 'tools/data/forbidden_hex_development_library.json')['recipes']:
        if recipe['category'] != 'vfx':
            continue
        evidence = [dict(entry, current=sha(root / entry['path']) if (root / entry['path']).is_file() else None) for entry in recipe['entrypoints']]
        stale = [entry['symbol'] for entry in evidence if entry['current'] != entry['sha256']]
        rows.append(dict(kind='配方', id=recipe['id'], title=recipe['title'], grade='不合格' if stale else '常规保留',
                         reason=('版本见证不合格：' + '、'.join(stale) + ' 的登记源码摘要与当前文件不符；不得据此签收。需复核方法语义，不判运行失败。') if stale else '登记的入口文件摘要一致；只证明版本，不评整招观感。',
                         entrypoints=evidence, budget=recipe['budget']))
    hosts = {host['path']: host for host in library.host_index(root, catalog)}
    geometry = re.compile(r'\b(SpellGeometry|SpellVisualPainter|SpellVfx|SpellCircleRenderer|VisualTrail)\s*\.\s*(\w+)\s*\(')
    for key, source_text in source_files.items():
        symbols = sorted({'.'.join(match) for match in geometry.findall(source_text)})
        if symbols:
            hosts.setdefault(key, dict(path=key, effect_cards=[], direct_calls=[]))['geometry_calls'] = symbols
    for host in hosts.values():
        fixture = host.get('domain') == 'test' or any(word in Path(host['path']).stem for word in ('Tests', 'Test', 'Review', 'Smoke', 'Check'))
        rows.append(dict(kind='测试线索' if fixture else '宿主线索', id=host['path'], grade='不参评' if fixture else '待证',
                         reason='测试或审阅入口，不算正式效果。' if fixture else '源码调用线索，可能是辅助层或多个效果；不是独立效果数量。', **host))
    for directory in ('particles', 'visual/materials', 'shaders'):
        for path in sorted((assets / directory).rglob('*')):
            if path.is_file():
                rows.append(dict(kind='支撑资源', id=path.relative_to(assets).as_posix(), grade='不参评',
                                 reason='描述、材质或渲染资源；不按单张图或单个效果评级。', sha256=sha(path)))
    return rows


def add_review_evidence(rows, evidence):
    config = read(evidence)
    for item in config:
        row = next(row for row in rows if row['kind'] == '效果' and row['id'] == item['id'])
        if item['contact'] not in item['files']:
            raise ValueError('Unpinned evidence contact sheet')
        for source, digest in item['files'].items():
            if sha(evidence.parent / source) != digest:
                raise ValueError(f'Stale review evidence: {source}')
        for source, digest in item['project_files'].items():
            if sha(library.ROOT / source) != digest:
                raise ValueError(f'Effect inputs changed since review: {source}')
        row.update(grade=item['grade'], reason=item['reason'], evidence=item['files'], project_files=item['project_files'])
        row['evidence_image'] = 'data:image/png;base64,' + base64.b64encode((evidence.parent / item['contact']).read_bytes()).decode()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', required=True, type=Path)
    parser.add_argument('--evidence', type=Path)
    parser.add_argument('--out', required=True, type=Path)
    args = parser.parse_args()
    root = library.ROOT
    audit = library.inspect(root)
    if audit['errors']:
        parser.error('Catalog audit failed: ' + '; '.join(audit['errors']))
    out = args.out.resolve()
    if out == root or root in out.parents:
        parser.error('Use a new review directory outside the project')
    rows = build_rows(root, args.pack, read(root / 'tools/data/particle_review_choices.json')['textures'])
    if args.evidence:
        add_review_evidence(rows, args.evidence)
    template = Path(__file__).with_name('review_board.html').read_text(encoding='utf-8')
    summary = Counter(row['grade'] for row in rows if row['kind'] in ('贴图', '效果', '配方'))
    out.mkdir(exist_ok=False)
    (out / 'index.html').write_text(template.replace('__ROWS__', json.dumps(rows, ensure_ascii=False).replace('<', '\\u003c')), encoding='utf-8')
    (out / 'inventory.json').write_text(json.dumps([{key: value for key, value in row.items() if key not in ('preview', 'evidence_image')} for row in rows], ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(dict(types=Counter(row['kind'] for row in rows), object_grades=summary), ensure_ascii=False))


if __name__ == '__main__':
    main()
