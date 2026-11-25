"""Build an offline, lossless working set from the shipped Forbidden Hex PNGs."""
import argparse
import hashlib
import io
import json
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools'))
from particle_library import slots
from pixelfx.convert_sheet import MAX_BYTES, decode_png, encode_png

RES = Path('src/main/resources')
TEXTURES = RES / 'assets/forbidden_hex/textures'
IRON = 'META-INF/third_party_notices.txt'
USAGE = 'META-INF/licenses/pixelfx-usage.txt'
PIXELFX = (USAGE, 'META-INF/licenses/pixelfx-MIT.txt', 'META-INF/licenses/pixelfx-NOTICE.md')
WARD = 'magic/rework/ward_impact.png'
BREWING = {'magic/vfx_brewing_mist.png', 'magic/vfx_brewing_ripple.png'}
PLAYER = 'src/main/java/com/example/akaishi/forbidden/forge/magic/visual/ReworkWardVisuals.java'
MIME = b'image/openraster'
LAYER = 'data/shipped.png'
CATALOG = Path('tools/data/particle_library.json')


def sha(data):
    return hashlib.sha256(data).hexdigest()


def write_new(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('xb') as stream:
        stream.write(data)


def json_bytes(value):
    return (json.dumps(value, ensure_ascii=False, indent=2) + '\n').encode('utf-8')


def mapping(text):
    result = {}
    for line_no, line in enumerate(text.splitlines(), 1):
        for name, original in re.findall(r'((?:particle|magic)/[\w/.-]+\.png)\s*<-\s*([\w.-]+\.png)', line):
            if name in result:
                raise ValueError(f'duplicate NOTICE mapping: {name}')
            result[name] = (original, line_no)
    return result


def match(text, pattern):
    found = re.search(pattern, text, re.MULTILINE)
    return found.group(1) if found else None


def record_source(name, maps, iron_text, usage):
    if name == WARD:
        if 'assets/forbidden_hex/textures/' + WARD not in usage.splitlines() or 'Original Forbidden Hex ward-impact arrangement' not in usage:
            raise ValueError('ward_impact usage attribution missing')
        return dict(status='documented_project_arrangement', author='Forbidden Hex', upstream_png=None,
                    upstream_png_sha256=None, generator='PixelFX', generator_version=match(usage, r'tooling, version ([\w.]+)'),
                    generator_commit=match(usage, r'^Commit: ([0-9a-f]{40})$'), notices=list(PIXELFX),
                    playback=dict(source=PLAYER, layout='vertical', frame_size=[96, 96], frames=15,
                                  source_fps=20, shared_mcmeta=False, frame_selection='per-hit age'))
    if name not in maps:
        return dict(status='unknown', upstream_png=None, upstream_commit=None, upstream_png_sha256=None, notices=[])
    original, line_no = maps[name]
    commit = match(iron_text, r'The two brewing textures were imported from upstream commit:\s*([0-9a-f]{40})') if name in BREWING else None
    return dict(status='documented_notice_mapping', library='Iron-Elden-Ring-Particle-library',
                author=match(iron_text, r'^\s*Author: (.+)$'), url=match(iron_text, r'^\s*Source: (.+)$'),
                license='MIT', upstream_png=original, upstream_png_sha256=None, upstream_commit=commit,
                upstream_commit_status='documented' if commit else 'unknown', notices=[IRON], mapping_line=line_no)


def legacy_textures(root):
    catalog = json.loads((root / CATALOG).read_text(encoding='utf-8'))
    particle = {'particle/' + item.split(':')[1] + '.png' for item in slots(catalog['legacy_mote'])}
    magic = {'magic/' + name + '.png' for name in catalog['legacy_magic_textures']}
    if (len(particle), len(magic)) != (70, 20):
        raise ValueError('expected 70 legacy particle and 20 legacy magic texture IDs in catalog')
    return particle | magic


def inventory(root, legacy=None):
    base = root / TEXTURES
    if legacy is None:
        legacy = legacy_textures(root)
    paths = sorted(path.relative_to(base).as_posix() for group in ('particle', 'magic') for path in (base / group).rglob('*.png'))
    missing = (legacy | {WARD}) - set(paths)
    if missing:
        raise ValueError('missing baseline PNG: ' + ', '.join(sorted(missing)))
    return paths


def read_texture(path, name):
    try:
        if path.stat().st_size > MAX_BYTES:
            raise ValueError(f'PNG exceeds {MAX_BYTES} bytes')
        png = path.read_bytes()
        width, height, rgba = decode_png(png)
        offset = 8
        while offset < len(png):
            if png[offset + 4:offset + 8] in (b'acTL', b'fcTL', b'fdAT'):
                raise ValueError('animated PNG (APNG) is not supported')
            offset += 12 + int.from_bytes(png[offset:offset + 4], 'big')
        metadata = path.with_suffix('.png.mcmeta')
        if metadata.exists():
            sections = json.loads(metadata.read_text(encoding='utf-8-sig'))
            if not isinstance(sections, dict) or 'animation' in sections:
                raise ValueError('invalid metadata or unsupported .mcmeta animation')
        return png, width, height, rgba
    except (ValueError, zlib.error) as error:
        raise ValueError(f'{name}: {error}') from error


def thumbnail(width, height, rgba):
    bound = min(256, max(width, height))
    thumb_w, thumb_h = (max(1, dim * bound // max(width, height)) for dim in (width, height))
    data = bytearray()
    for row in range(thumb_h):
        for col in range(thumb_w):
            offset = ((row * height // thumb_h) * width + col * width // thumb_w) * 4
            data.extend(rgba[offset:offset + 4])
    return encode_png(thumb_w, thumb_h, data)


def ora_bytes(asset_id, png, width, height, rgba):
    image = ET.Element('image', version='0.0.3', w=str(width), h=str(height), name=asset_id)
    ET.SubElement(ET.SubElement(image, 'stack'), 'layer', name='Shipped PNG - editable copy', src=LAYER,
                  attrib={'x': '0', 'y': '0', 'opacity': '1.0', 'visibility': 'visible', 'composite-op': 'svg:src-over'})
    output = io.BytesIO()
    with zipfile.ZipFile(output, 'w') as archive:
        for name, data in [('mimetype', MIME), ('stack.xml', ET.tostring(image, encoding='utf-8')), (LAYER, png),
                           ('mergedimage.png', png), ('Thumbnails/thumbnail.png', thumbnail(width, height, rgba))]:
            archive.writestr(zipfile.ZipInfo(name), data)
    return output.getvalue()


def verify_ora(data, png, width, height):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        first = archive.infolist()[0]
        if first.filename != 'mimetype' or first.compress_type != zipfile.ZIP_STORED or archive.read('mimetype') != MIME:
            raise ValueError('invalid OpenRaster container')
        image = ET.fromstring(archive.read('stack.xml'))
        layers = image.findall('./stack/layer')
        if (image.get('w'), image.get('h')) != (str(width), str(height)) or len(layers) != 1:
            raise ValueError('wrong OpenRaster canvas or layer count')
        if archive.read(layers[0].attrib['src']) != png or archive.read('mergedimage.png') != png:
            raise ValueError('embedded layer/merged image differs from shipped PNG')


def sheet(frames, columns, side):
    width = columns * side
    height = ((len(frames) + columns - 1) // columns) * side
    canvas = bytearray(bytes((39, 43, 49, 255)) * width * height)
    for index, (src_w, src_h, rgba) in enumerate(frames):
        draw_w, draw_h = (max(1, dim * side // max(src_w, src_h)) for dim in (src_w, src_h))
        left, top = (side - draw_w) // 2, (side - draw_h) // 2
        for row in range(side):
            for col in range(side):
                bg = 50 if ((row // 8) ^ (col // 8)) & 1 else 34
                dest = (((index // columns) * side + row) * width + (index % columns) * side + col) * 4
                if not (left <= col < left + draw_w and top <= row < top + draw_h):
                    canvas[dest:dest + 3] = bytes((bg, bg, bg))
                    continue
                src_row = (2 * (row - top) + 1) * src_h // (2 * draw_h)
                src_col = (2 * (col - left) + 1) * src_w // (2 * draw_w)
                src = (src_row * src_w + src_col) * 4
                alpha = rgba[src + 3]
                canvas[dest:dest + 3] = bytes((channel * alpha + bg * (255 - alpha) + 127) // 255 for channel in rgba[src:src + 3])
    return encode_png(width, height, canvas)


def gallery(records):
    rows = ['<!doctype html><meta charset="utf-8"><title>Forbidden Hex | Texture sources</title>',
            '<style>body{font:16px sans-serif;color:#eaecef;background:#23262c;margin:2em}section{display:flex;flex-wrap:wrap;gap:.7em}figure{margin:0;padding:.5em;background:#30343b;width:11em}img{image-rendering:pixelated;max-width:100%}a{color:#a9dcff}small{color:#c0c5cc}</style>',
            '<h1>Forbidden Hex · Editable texture copies</h1><p>Single shipped raster, not original layers. Select ORA to edit a copy. Checkerboard is preview only.</p>']
    families = {Path(item['texture_path']).parent.as_posix() for item in records}
    for family in sorted(families, key=lambda name: (name.split('/')[0] != 'particle', name)):
        rows.append(f'<h2>{family}</h2><section>')
        for item in records:
            name = item['texture_path']
            if str(Path(name).parent.as_posix()) != family:
                continue
            preview = 'preview/ward_frames.png' if name == WARD else item['png_copy']
            fit = ' height="144" style="object-fit:contain"' if name != WARD and item['size'][0] != item['size'][1] else ''
            rows.append(f'<figure><img width="144"{fit} src="{preview}" alt="{name}"><figcaption>{Path(name).stem}<br><a href="{item["working_copy"]}">ORA</a> · <a href="{item["png_copy"]}">PNG</a></figcaption></figure>')
        rows.append('</section>')
    return '\n'.join(rows).encode('utf-8')


def package(root, out, *, verify):
    root, out = root.resolve(), out.resolve()
    if out.is_relative_to(root) or root.is_relative_to(out):
        raise ValueError('output must be a new directory outside the repository')
    if not verify:
        out.mkdir(parents=True, exist_ok=False)

    def artifact(relative, data):
        path = out / relative
        if verify:
            if path.read_bytes() != data:
                raise ValueError(f'changed artifact: {relative}')
        else:
            write_new(path, data)

    notices = {name: (root / RES / name).read_bytes() for name in (IRON, *PIXELFX)}
    iron_text, usage = (notices[name].decode('utf-8-sig') for name in (IRON, USAGE))
    maps = mapping(iron_text)
    records, sheets = [], {'particle': [], 'magic': [], 'ward_frames': []}
    evidence = {}
    for name, data in notices.items():
        evidence[name] = {'source': (RES / name).as_posix(), 'copy': name, 'sha256': sha(data)}
        artifact(name, data)
    legacy = legacy_textures(root)
    paths = inventory(root, legacy)
    if legacy - maps.keys():
        raise ValueError('missing baseline NOTICE mapping: ' + ', '.join(sorted(legacy - maps.keys())))
    if set(maps) - set(paths) or WARD in maps:
        raise ValueError('unexpected or conflicting NOTICE target')
    for name in paths:
        if not re.fullmatch(r'[a-z0-9_./-]+\.png', name):
            raise ValueError(f'unexpected texture path: {name}')
        png, width, height, rgba = read_texture(root / TEXTURES / name, name)
        required_size = (96, 1440) if name == WARD else (32, 32) if name in legacy else None
        if required_size and (width, height) != required_size:
            raise ValueError(f'{name}: expected baseline dimensions {required_size}, got {(width, height)}')
        source = record_source(name, maps, iron_text, usage)
        asset_id = 'forbidden_hex:textures/' + name
        copy = 'png/' + name
        work = 'editable/' + name[:-4] + '.ora'
        artifact(copy, png)
        ora = ora_bytes(asset_id, png, width, height, rgba)
        artifact(work, ora)
        if verify:
            verify_ora((out / work).read_bytes(), png, width, height)
        alpha = rgba[3::4]
        group = 'ward_frames' if name == WARD else name.split('/')[0]
        first_cell = len(sheets[group])
        if name == WARD:
            frame_bytes = width * width * 4
            for offset in range(0, len(rgba), frame_bytes):
                sheets[group].append((width, width, rgba[offset:offset + frame_bytes]))
        else:
            sheets[group].append((width, height, rgba))
        records.append(dict(asset_id=asset_id, texture_path=name, source_png=(TEXTURES / name).as_posix(),
                            png_copy=copy, png_sha256=sha(png), working_copy=work, ora_sha256=sha(ora),
                            size=[width, height], rgba_sha256=sha(rgba), alpha_sha256=sha(alpha),
                            alpha_counts=dict(transparent=alpha.count(0), partial=len(alpha)-alpha.count(0)-alpha.count(255), opaque=alpha.count(255)),
                            provenance=source, preview=dict(sheet=f'preview/{group}.png', first_cell=first_cell,
                                                           cells=len(sheets[group])-first_cell)))
    previews = {}
    for group, frames in sheets.items():
        cols = 10 if group == 'particle' else 5
        preview = sheet(frames, cols, 96)
        path = f'preview/{group}.png'
        artifact(path, preview)
        previews[path] = dict(columns=cols, cell_px=96, row_major=True, count=len(frames), sha256=sha(preview))
    artifact('index.html', gallery(records))
    manifest = json_bytes(dict(schema=1, kind='single-raster working copies from shipped PNGs; not original layer history',
                               digest='SHA-256; RGBA and alpha are decoded row-major, straight, including hidden RGB',
                               unknowns='null upstream commit/hash means unverified, not a SHA of the shipped PNG; ward has no upstream PNG',
                               notices=evidence, previews=previews, assets=records))
    artifact('manifest.json', manifest)
    return dict(assets=len(records), iron_notice_mappings=len(maps), unknown_source_ids=[item['asset_id'] for item in records if item['provenance']['status']=='unknown'],
                unknown_iron_commits=sum(item['provenance'].get('upstream_commit_status')=='unknown' for item in records),
                ward_frames=len(sheets['ward_frames']), manifest_sha256=sha(manifest))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=('export', 'verify'))
    parser.add_argument('--out', required=True, type=Path, help='explicit external package directory; export refuses existing paths')
    args = parser.parse_args()
    try:
        if args.action == 'export':
            package(ROOT, args.out, verify=False)
        result = package(ROOT, args.out, verify=True)
        report = json_bytes(dict(result, checked='all required artifacts reread against current formal PNGs and notices; single ORA layer and merged PNG byte-identical',
                                 not_checked=['native editor save/reopen', 'upstream PNG bytes', 'JAR', 'game playback', 'user art acceptance']))
        if args.action == 'export':
            write_new(args.out / 'verification.json', report)
        elif (args.out / 'verification.json').read_bytes() != report:
            raise ValueError('verification receipt differs')
        print(report.decode('utf-8'))
    except (OSError, ValueError, zipfile.BadZipFile) as error:
        parser.exit(1, f'{error}\n')


if __name__ == '__main__':
    main()
