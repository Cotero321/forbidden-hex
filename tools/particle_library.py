"""Read-only authoring catalog and release checks, not a Forge effect loader."""

import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[1]
JAVA = Path('src/main/java/com/example/akaishi/forbidden')
ASSETS = 'assets/forbidden_hex/'
FAMILIES = ('particles/', 'textures/particle/', 'textures/magic/', 'visual/materials/')
CALL = re.compile(r'\.(addParticle|addAlwaysVisibleParticle|sendParticles)\s*\(|\bAkaishiMagicParticles\.(trail|ring|converge|burst|photon)\s*\((?!\s*\))')
HOST_PREFIX = {'magic': ('forge/magic/', 'magic/'), 'boss': ('boss/',), 'device': ('block/',),
               'brewing': ('brewing/',), 'sanity': ('sanity/',), 'altar': ('life/altar/',)}


def java(text):
    return re.sub(r'/\*.*?\*/|//[^\n]*', '', text, flags=re.S)


def authoring_recipes(text, query=''):
    section = re.search(r'^## 配方卡[ \t]*\n(.*?)(?=^## |\Z)', text, re.M | re.S)
    if not section:
        raise ValueError('missing authoring recipe section')
    cards = {}
    for paragraph in re.split(r'(?=^\*\*R\d+\b)', section[1], flags=re.M):
        if not paragraph.strip():
            continue
        match = re.fullmatch(r'\*\*(R\d+)\s+([^\n]+?)\*\*\s*(.+)', paragraph.strip(), re.S)
        if not match or match[1] in cards:
            raise ValueError('invalid or duplicate authoring recipe: ' + paragraph[:32])
        cards[match[1]] = {'id': match[1], 'title': match[2], 'instructions': match[3]}
    if not cards:
        raise ValueError('empty authoring recipe section')
    query = query.strip().casefold()
    if not query:
        return [{'id': card['id'], 'title': card['title']} for card in cards.values()]
    if re.fullmatch(r'r\d+', query):
        return [cards[query.upper()]] if query.upper() in cards else []
    return [card for card in cards.values() if query in (card['title'] + ' ' + card['instructions']).casefold()]


def slots(layout):
    names = list(layout['sources']) + [f'{ink}_{suffix}' for ink in layout['inks'] for _, suffix in layout['carriers']]
    return ['forbidden_hex:spell_mote_' + name for name in names]


def locate(catalog, identity):
    for card in catalog['effects']:
        if card['id'] == identity:
            return dict(card, bindings=catalog['bindings'][identity], kind='authoring_card')
    legacy = slots(catalog['legacy_mote'])
    if identity in legacy:
        suffix = identity.split(':')[1]
        return {'sprite': identity, 'kind': 'legacy_variant', 'wire_slot': legacy.index(identity),
                'type': 'forbidden_hex:spell_mote', 'png': ASSETS + 'textures/particle/' + suffix + '.png',
                'source_pack_id': 'forbidden_hex:textures/particle/' + suffix + '.png'}
    raise ValueError('unknown effect card or legacy sprite ID: ' + identity)


def check_axes(root, layout):
    def read(name):
        return java((root / JAVA / 'magic' / name).read_text(encoding='utf-8'))

    sources = re.findall(r'^\s*[A-Z_]+\("(\w+)"', read('table/MagicSource.java'), re.M)
    ink_names = re.findall(r'\bm\.put\(MagicIds\.Ink\.(\w+),', read('table/MagicInkTable.java'))
    ink_class = re.search(r'\bclass\s+Ink\s*\{(.*?)^    \}', read('table/MagicIds.java'), re.M | re.S)
    if not ink_class:
        return ['cannot locate MagicIds.Ink; review Java layout']
    constants = dict(re.findall(r'String\s+(\w+)\s*=\s*"(\w+)"', ink_class.group(1)))
    carriers = re.findall(r'^\s*([A-Z_]+)\s*,?\s*$', read('visual/SpellCarrierForm.java'), re.M)
    styles = re.findall(r'\bm\.put\(MagicIds\.Ink\.(\w+),', read('particle/MagicInkStyle.java'))
    expected = (layout['sources'], layout['inks'], [name for name, _ in layout['carriers']], layout['inks'])
    actual = (sources, [constants.get(name) for name in ink_names], carriers, [constants.get(name) for name in styles])
    errors = [f'legacy {axis} order changed: {values}' for axis, values, wanted in zip(('source', 'ink', 'carrier', 'motion style'), actual, expected) if values != wanted]
    errors.extend(legacy_source_guard(read('particle/AkaishiMagicParticles.java'), read('particle/SpellMoteOptions.java')))
    return errors


def legacy_source_guard(selection, codec):
    expected = {
        'selection': (selection, ('return SOURCE_COUNT + ink * CARRIER_COUNT + carrier.ordinal();',
                                  'int ink = MagicInkTable.indexOf(inkId);',
                                  'return source == null ? 0 : Math.floorMod(source.ordinal(), SOURCE_COUNT);')),
        'codec': (codec, ('return (variant & 0xFF) << 24 | rgb & 0xFFFFFF;',
                          'return new SpellMoteOptions(packed >>> 24 & 0xFF, packed & 0xFFFFFF);',
                          'buf.writeInt(packed());', 'return unpack(buf.readInt());')),
    }
    errors = []
    for role, (source, invariants) in expected.items():
        body = re.sub(r'\s+', '', java(source))
        if any(re.sub(r'\s+', '', expression) not in body for expression in invariants):
            errors.append('review legacy ' + role + ' source contract; do not renumber or truncate wire slots')
    return errors


def resource_map(root, notices):
    result, errors = {}, []
    for folder in ('src/main/resources', 'src/generated/resources'):
        base = root / folder
        paths = [base / name for name in notices if (base / name).is_file()]
        for family in FAMILIES:
            paths.extend(path for path in (base / ASSETS / family).rglob('*') if path.is_file())
        for path in paths:
            key = path.relative_to(base).as_posix()
            if key in result:
                errors.append('duplicate source resource: ' + key)
            else:
                result[key] = path.read_bytes()
    errors.extend('missing notice: ' + name for name in notices if not result.get(name))
    return result, errors


def check_resources(resources, catalog):
    errors = []
    expected = slots(catalog['legacy_mote'])
    if len(expected) != len(set(expected)) or len(expected) > 256:
        errors.append('duplicate legacy slot or packed index overflow')
    for path, data in resources.items():
        if path.startswith(ASSETS + 'particles/') and path.endswith('.json'):
            textures = json.loads(data).get('textures')
            if not isinstance(textures, list) or not textures:
                errors.append('empty or invalid sprite list: ' + path)
                continue
            for texture in textures:
                if isinstance(texture, str) and texture.startswith('forbidden_hex:'):
                    png = ASSETS + 'textures/particle/' + texture.split(':', 1)[1] + '.png'
                    if png not in resources:
                        errors.append(f'{path} references missing {png}')
                elif not isinstance(texture, str) or not re.fullmatch(r'(?:minecraft:)?[a-z0-9_/.-]+', texture):
                    errors.append(f'{path}: unverified external or invalid sprite {texture!r}')
    for name in ('spell_mote', 'photon'):
        key = ASSETS + 'particles/' + name + '.json'
        actual = json.loads(resources[key])['textures']
        wanted = expected if name == 'spell_mote' else ['forbidden_hex:spell_mote_white']
        if actual != wanted:
            errors.append(f'{key}: sprite slot order or identity changed')
        for texture in wanted:
            path = ASSETS + 'textures/particle/' + texture.split(':')[1] + '.png'
            if path not in resources:
                errors.append('missing slot texture: ' + path)
    hit = ASSETS + 'textures/magic/rework/ward_impact.png'
    if hit not in resources or hit + '.mcmeta' in resources:
        errors.append('ward impact must use the instance-indexed strip, not shared mcmeta')
    notice = resources.get('META-INF/third_party_notices.txt', b'').decode('utf-8')
    for key, fragments in {
        'META-INF/third_party_notices.txt': ['Iron-Elden-Ring-Particle-library', 'Copyright (c) 2026 shuimo0413', 'Permission is hereby granted', 'THE SOFTWARE IS PROVIDED'],
        'META-INF/licenses/pixelfx-usage.txt': [hit, '5294518ce7c72e48b6100a744596e0acf57f2826'],
        'META-INF/licenses/pixelfx-MIT.txt': ['Permission is hereby granted', 'THE SOFTWARE IS PROVIDED'],
        'META-INF/licenses/pixelfx-NOTICE.md': ['Hugo Duprez', 'Hollow Crown'],
    }.items():
        if any(fragment.encode() not in resources.get(key, b'') for fragment in fragments):
            errors.append('missing attribution text: ' + key)
    mapped = re.findall(r'((?:particle|magic)/[\w/]+\.png)\s*<-\s*([\w.-]+\.png)', notice)
    targets = [ASSETS + 'textures/' + dest for dest, _ in mapped]
    if hit in targets:
        errors.append('PixelFX ward strip incorrectly attributed to Iron-Elden')
    if len(set(targets)) != len(targets) or any(dest not in resources for dest in targets):
        errors.append('duplicate or missing mapped third-party texture')
    required = {ASSETS + 'textures/particle/' + item.split(':')[1] + '.png' for item in expected}
    required.update(ASSETS + 'textures/magic/' + name + '.png' for name in catalog['legacy_magic_textures'])
    if not required.issubset(targets):
        errors.append('missing provenance mapping: ' + ', '.join(sorted(required.difference(targets))))
    legacy_pairs = sorted(f'{dest} <- {original}' for dest, original in mapped if ASSETS + 'textures/' + dest in required)
    if hashlib.sha256('\n'.join(legacy_pairs).encode()).hexdigest() != catalog['legacy_origin_pairs_sha256']:
        errors.append('legacy source mapping changed: verify author and upstream before updating the catalog')
    return errors


def unaudited_assets(root, resources, catalog):
    known = {ASSETS + 'textures/particle/' + item.split(':')[1] + '.png' for item in slots(catalog['legacy_mote'])}
    known.update(ASSETS + 'textures/magic/' + name + '.png' for name in catalog['legacy_magic_textures'])
    known.add(ASSETS + 'textures/magic/rework/ward_impact.png')
    pending = []
    for key in sorted(resources.keys() - known):
        if not key.endswith('.png'):
            continue
        record = catalog['additional_asset_records'].get(key, {})
        source = record.get('source', '')
        evidence = Path(record.get('evidence', ''))
        local_evidence = not evidence.is_absolute() and (root / evidence).resolve().is_relative_to(root.resolve()) and (root / evidence).is_file()
        if (not source.strip() or not record.get('license', '').strip() or not record.get('author', '').strip()
                or record.get('sha256') != hashlib.sha256(resources[key]).hexdigest()
                or not local_evidence):
            pending.append(key)
    return pending


def check_archive(archive, resources):
    counts = Counter(archive.namelist())
    errors = []
    for key, content in resources.items():
        if counts[key] != 1:
            errors.append(f'archive count {counts[key]}: {key}')
        elif archive.read(key) != content:
            errors.append('archive differs: ' + key)
    for key in counts.keys() - resources.keys():
        if not key.endswith('/') and any(key.startswith(ASSETS + family) for family in FAMILIES):
            errors.append('archive stale extra: ' + key)
    if any(key.startswith('META-INF/jarjar/') and not key.endswith('/') for key in counts):
        errors.append('unexpected nested mod in the release artifact')
    if any('apricityui' in key.lower() for key in counts):
        errors.append('unexpected ApricityUI resources or classes in the release artifact')
    for key in counts:
        if key.endswith('.class') and b'com/sighs/apricityui/' in archive.read(key):
            errors.append('unexpected ApricityUI class reference in the release artifact: ' + key)
    mods = archive.read('META-INF/mods.toml') if counts['META-INF/mods.toml'] == 1 else b''
    if re.search(rb'(?im)^\s*modId\s*=\s*"apricityui"', mods):
        errors.append('unexpected ApricityUI dependency in mods.toml')
    if not any(re.search(rb'(?m)^\s*modId\s*=\s*"forbidden_hex"', section) for section in re.findall(rb'\[\[mods\]\]([^\[]*)', mods)):
        errors.append('missing Forbidden Hex mod identity')
    for name in ('AkaishiMod', 'forbidden/magic/particle/AkaishiMagicParticles', 'forbidden/magic/particle/SpellMoteOptions', 'forbidden/forge/magic/particle/SpellMoteParticle'):
        key = 'com/example/akaishi/' + name + '.class'
        if counts[key] != 1 or archive.read(key)[:4] != b'\xca\xfe\xba\xbe':
            errors.append('missing compiled mod class: ' + key)
    return errors


def find_calls(root):
    found = {}
    for path in sorted((root / 'src/main/java').rglob('*.java')):
        kinds = sorted({first or second for first, second in CALL.findall(java(path.read_text(encoding='utf-8-sig')))})
        if kinds:
            found[path.relative_to(root).as_posix()] = kinds
    return found


def host_index(root, catalog):
    cards = {}
    for card in catalog['effects']:
        relative = (JAVA / card['entry'].split('#', 1)[0]).as_posix()
        cards.setdefault(relative, []).append(card['id'])
    calls = find_calls(root)
    hosts = []
    for path in sorted(calls.keys() | cards.keys()):
        relative = path.removeprefix(JAVA.as_posix() + '/')
        domain = next((domain for domain, prefixes in HOST_PREFIX.items() if relative.startswith(prefixes)), 'unclassified')
        if path.endswith(('Test.java', 'Tests.java')):
            domain = 'test'
        hosts.append({'path': path, 'domain': domain, 'direct_calls': calls.get(path, []), 'effect_cards': cards.get(path, [])})
    return hosts


def check_entry(source, symbol, witness):
    source = java(source)
    signatures = re.finditer(r'\b(?:void|Component)\s+' + re.escape(symbol) + r'\s*\([^()]*\)\s*\{', source)
    for signature in signatures:
        depth = 1
        for brace in re.finditer(r'[{}]', source[signature.end():]):
            depth += 1 if brace.group() == '{' else -1
            if not depth:
                body = source[signature.end():signature.end() + brace.start()]
                if witness and ''.join(witness.split()) in ''.join(body.split()):
                    return True
                break
    return False


def inspect(root, artifact=None):
    catalog = json.loads((root / 'tools/data/particle_library.json').read_bytes())
    layout = catalog['legacy_mote']
    resources, errors = resource_map(root, catalog['notices'])
    errors.extend(check_axes(root, layout))
    errors.extend(check_resources(resources, catalog))
    ids = set()
    for effect in catalog['effects']:
        identity = effect['id']
        path, symbol = effect['entry'].split('#')
        if identity in ids or not re.fullmatch(r'forbidden_hex:[a-z0-9_]+/[a-z0-9_/]+', identity):
            errors.append('duplicate or invalid catalog id: ' + identity)
        ids.add(identity)
        domain = identity.partition(':')[2].partition('/')[0]
        if not path.startswith(HOST_PREFIX.get(domain, ())):
            errors.append('review catalog domain/host mismatch: ' + identity)
        if not all(isinstance(effect.get(field), str) and effect[field].strip() for field in ('trigger', 'anchor', 'stop', 'renderer', 'cost')):
            errors.append('incomplete effect card: ' + identity)
        if not check_entry((root / JAVA / path).read_text(encoding='utf-8'), symbol, catalog['entry_witness'].get(identity)):
            errors.append('missing entry or effect-specific behavior marker: ' + effect['entry'])
    if ids != set(catalog['bindings']):
        errors.append('effect and asset-binding ID sets differ')
    for identity, bindings in catalog['bindings'].items():
        if not bindings or any(not re.fullmatch(r'minecraft:[a-z0-9_]+', binding) and ASSETS + binding not in resources for binding in bindings):
            errors.append('missing bound resource: ' + identity)
    if artifact:
        with zipfile.ZipFile(artifact) as archive:
            errors.extend(check_archive(archive, resources))
    pending = unaudited_assets(root, resources, catalog)
    if artifact and pending:
        errors.append('unreviewed new textures: ' + ', '.join(pending))
    return {'resources_checked': len(resources), 'legacy_slots': len(slots(layout)), 'catalog_cards': len(ids),
            'artifact': str(artifact) if artifact else None,
            'artifact_sha256': hashlib.sha256(artifact.read_bytes()).hexdigest() if artifact else None,
            'pending_provenance': pending, 'errors': errors, 'not_checked': ['runtime', 'gameplay parity', 'art acceptance', 'legal clearance']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='action', required=True)
    commands.add_parser('calls', help='Inventory direct Java call patterns; not a count of runtime effects')
    commands.add_parser('hosts', help='Group hosts of direct emissions and cataloged effects; separates test fixtures')
    commands.add_parser('check').add_argument('--jar', type=Path)
    commands.add_parser('list').add_argument('query', nargs='?', default='')
    commands.add_parser('recipes', help='Search development recipes, not registered effects').add_argument('query', nargs='?', default='')
    commands.add_parser('lookup').add_argument('id', help='Exact effect card ID or legacy sprite ID')
    args = parser.parse_args()
    if args.action == 'calls':
        report = find_calls(ROOT)
    elif args.action == 'hosts':
        report = host_index(ROOT, json.loads((ROOT / 'tools/data/particle_library.json').read_bytes()))
    elif args.action == 'recipes':
        report = authoring_recipes((ROOT / 'docs/visual-resources/particle-recipes.md').read_text(encoding='utf-8'), args.query)
    elif args.action in ('list', 'lookup'):
        catalog = json.loads((ROOT / 'tools/data/particle_library.json').read_bytes())
        if args.action == 'list':
            report = [card for card in catalog['effects'] if args.query.casefold() in ' '.join(card.values()).casefold()]
        else:
            report = locate(catalog, args.id)
    else:
        report = inspect(ROOT, args.jar)
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return int(isinstance(report, dict) and bool(report.get('errors')))


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        sys.exit(f'Particle library check failed: {error}')
