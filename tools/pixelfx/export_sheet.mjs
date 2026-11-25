// Developer-only PixelFX export. No npm packages and no Forge runtime dependency.
// Use only the pinned, reviewed upstream or an authorized task working copy.
import { existsSync, mkdirSync, writeFileSync, realpathSync } from 'node:fs';
import { resolve, join, relative, isAbsolute, dirname, basename } from 'node:path';
import { pathToFileURL } from 'node:url';

async function main() {
  const args = process.argv.slice(2), flags = {};
  for (let i = 0; i < args.length; i += 2) {
    if (!['--source', '--id', '--out', '--fps'].includes(args[i]) || !args[i + 1] || flags[args[i]])
      throw new Error('Usage: node export_sheet.mjs --source DIR --id category/effect --out NEW_DIR [--fps N]');
    flags[args[i]] = args[i + 1];
  }
  if (!flags['--source'] || !flags['--id'] || !flags['--out']) throw new Error('source, id and out are required');
  const source = realpathSync(resolve(flags['--source']));
  const requestedOutput = resolve(flags['--out']);
  // Resolve existing parents so a Windows junction cannot redirect into source.
  const output = join(realpathSync(dirname(requestedOutput)), basename(requestedOutput)), id = flags['--id'];
  const withinSource = relative(source, output);
  if (!withinSource || (!isAbsolute(withinSource) && withinSource !== '..' && !withinSource.startsWith('..\\') && !withinSource.startsWith('../')))
    throw new Error('Output must be outside the protected source tree');
  if (!/^[a-z0-9_-]+\/[a-z0-9_-]+$/.test(id)) throw new Error('Expected explicit category/effect ID');
  if (existsSync(output)) throw new Error(`Refusing existing output: ${output}`);
  const fps = flags['--fps'] === undefined ? undefined : Number(flags['--fps']);
  if (fps !== undefined && (!Number.isFinite(fps) || fps <= 0 || fps > 240)) throw new Error('fps must be in (0,240]');
  const { loadEffect, renderFrames, spriteSheet, contactSheet } = await import(pathToFileURL(join(source, 'tools/lib/fxlib.mjs')).href);
  const { encodePNG } = await import(pathToFileURL(join(source, 'tools/lib/png.mjs')).href);
  const fx = await loadEffect(id, join(source, 'src/fx'));
  const meta = fx.meta;
  if (!Array.isArray(meta.size) || meta.size.length !== 2 || !meta.size.every(v => Number.isInteger(v) && v > 0 && v <= 1024)
      || !Array.isArray(meta.origin) || meta.origin.length !== 2 || !meta.origin.every(Number.isFinite)
      || !Number.isFinite(meta.duration) || meta.duration <= 0
      || !Number.isFinite(fps ?? meta.fps) || (fps ?? meta.fps) <= 0 || (fps ?? meta.fps) > 240)
    throw new Error('Invalid or unbounded source metadata');
  const count = Math.max(1, Math.round(meta.duration * (fps ?? meta.fps)) + (meta.loop ? 0 : 1));
  const cols = Math.min(count, Math.max(1, Math.ceil(Math.sqrt(count * meta.size[1] / meta.size[0]))));
  if (count > 4096 || cols * Math.ceil(count / cols) * meta.size[0] * meta.size[1] > 16_777_216)
    throw new Error('Export exceeds frame/pixel limit');
  const rendered = renderFrames(fx, { actor: false, fps });
  const name = id.split('/')[1];
  const sheet = spriteSheet(fx, rendered, name);
  const { w: width, h: height } = sheet.json.meta.size;
  const rgba = new Uint8ClampedArray(width * height * 4);
  // Do NOT canvas.paste onto a transparent target: preserve straight RGBA bytes.
  for (let i = 0; i < rendered.n; i++) {
    const { x, y } = sheet.json.frames[i].frame;
    const frame = rendered.frames[i].clear;
    for (let row = 0; row < rendered.h; row++)
      rgba.set(frame.subarray(row * rendered.w * 4, (row + 1) * rendered.w * 4), ((y + row) * width + x) * 4);
  }
  const png = encodePNG(width, height, rgba);
  const contact = contactSheet(fx, rendered, { max: 6, zoom: Math.max(...meta.size) <= 192 ? 2 : 1 });
  // Parent must already exist. Nonrecursive mkdir fails if another writer races us.
  mkdirSync(output);
  writeFileSync(join(output, name + '.png'), png, { flag: 'wx' });
  writeFileSync(join(output, name + '.json'), JSON.stringify(sheet.json, null, 2) + '\n', { flag: 'wx' });
  mkdirSync(join(output, 'preview'));
  writeFileSync(join(output, 'preview/contact.png'), contact, { flag: 'wx' });
  console.log(JSON.stringify({ id, frames: rendered.n, fps: rendered.fps, output, alpha: 'straight RGBA copied from renderFrames.clear' }));
}

main().catch(error => { console.error(error.message); process.exitCode = 1; });
