"""Read-only development recipes and requirements; no runtime/mod installation."""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path, PureWindowsPath
import re

CATALOG = Path('tools/data/forbidden_hex_development_library.json')
CATEGORIES = {'code', 'item', 'block', 'armor', 'entity', 'ysm', 'gui', 'vfx', 'sfx', 'music', 'vocals', 'structure'}
IDENTIFIER = re.compile(r'[a-z][a-z0-9_.-]{0,95}\Z')
MAX_CATALOG = 1024 * 1024
MAX_SOURCE = 2 * 1024 * 1024
NOT_CHECKED = ['Implementation of the requested feature', 'Native editor/save-reopen and sensory acceptance',
               'Forge client/server runtime, shader compatibility and multiplayer performance',
               'Validity of caller-declared evidence; no evidence files were opened']


def _bounded(value, depth=0, count=None):
    count = [0] if count is None else count
    count[0] += 1
    if depth > 16 or count[0] > 16000:
        raise ValueError('Development data exceeds nesting/node safety bounds')
    if isinstance(value, dict):
        if len(value) > 256 or any(not isinstance(k, str) or len(k) > 256 for k in value):
            raise ValueError('Development object exceeds key bounds')
        for item in value.values():
            _bounded(item, depth + 1, count)
    elif isinstance(value, list):
        if len(value) > 256:
            raise ValueError('Development array exceeds 256 entries')
        for item in value:
            _bounded(item, depth + 1, count)
    elif isinstance(value, str):
        if len(value) > 4096:
            raise ValueError('Development string exceeds 4096 characters')
    elif type(value) is float and not math.isfinite(value):
        raise ValueError('Development numbers must be finite')
    elif type(value) is int and abs(value) > 10**100:
        raise ValueError('Development integer exceeds safety bound')
    elif value is not None and type(value) not in (str, int, float, bool):
        raise ValueError('Development values must be JSON data')


def parse_bounded_json(raw):
    # Reject excessive nesting before invoking the recursive JSON decoder.
    text = raw.decode('utf-8-sig')
    depth, quoted, escaped = 0, False, False
    for char in text:
        if quoted:
            if escaped:
                escaped = False
            elif char == '\\':
                escaped = True
            elif char == '"':
                quoted = False
        elif char == '"':
            quoted = True
        elif char in '[{':
            depth += 1
            if depth > 16:
                raise ValueError('Development JSON nesting exceeds 16')
        elif char in ']}':
            depth -= 1

    def pairs(items):
        obj = {}
        for key, value in items:
            if key in obj:
                raise ValueError('Duplicate development JSON key')
            obj[key] = value
        return obj

    def constant(_):
        raise ValueError('Non-finite JSON constants are forbidden')

    result = json.loads(text, object_pairs_hook=pairs, parse_constant=constant)
    _bounded(result)
    return result


def _page(items, offset, limit):
    if type(offset) is not int or offset < 0 or type(limit) is not int or not 1 <= limit <= 100:
        raise ValueError('offset must be >=0 and limit must be 1..100 integers')
    selected = items[offset:offset + limit]
    more = offset + len(selected) < len(items)
    return {'items':selected, 'offset':offset, 'count':len(selected), 'total_count':len(items),
            'has_more':more, 'next_offset':offset + len(selected) if more else None}


def _read(path, limit):
    if not path.is_file() or path.stat().st_size > limit:
        raise ValueError('Development input must be a regular file within its byte bound')
    with path.open('rb') as stream:
        raw = stream.read(limit + 1)
    if len(raw) > limit:
        raise ValueError('Development input grew beyond its byte bound')
    return raw


def _relative(root, name):
    if (not isinstance(name, str) or not name or len(name) > 1024 or Path(name).is_absolute()
            or PureWindowsPath(name).drive or '..' in name.replace('\\', '/').split('/')):
        raise ValueError('Catalog source must be a bounded project-relative path without traversal')
    resolved = (root / name).resolve()
    if not resolved.is_relative_to(root):
        raise ValueError('Catalog source resolves outside the project')
    return resolved


def _catalog(project_root, profile_path):
    root = Path(project_root).resolve(strict=True)
    profile = Path(profile_path).resolve(strict=True)
    if not root.is_dir() or not profile.is_relative_to(root):
        raise ValueError('Profile must resolve inside the project')
    baseline = parse_bounded_json(_read(profile, 256 * 1024))
    if not isinstance(baseline, dict) or not isinstance(baseline.get('baseline'), dict):
        raise ValueError('Project baseline is unavailable')
    raw = _read(_relative(root, CATALOG.as_posix()), MAX_CATALOG)
    data = parse_bounded_json(raw)
    if (not isinstance(data, dict) or type(data.get('schema_version')) is not int
            or data['schema_version'] != 1 or data.get('additional_mod_dependencies') != []):
        raise ValueError('Unsupported catalog or additional mod dependency policy')
    expected = baseline['baseline']
    baseline_fields = ('minecraft','loader','forge','java','architectury','geckolib')
    if any(k not in expected or expected[k] is None for k in baseline_fields):
        raise ValueError('Project profile is missing required version baseline fields')
    actual = data.get('baseline')
    if not isinstance(actual, dict) or any(actual.get(k) != expected.get(k) for k in
            baseline_fields):
        raise ValueError('Development library baseline differs from project profile')
    recipes = data.get('recipes')
    if not isinstance(recipes, list) or not 1 <= len(recipes) <= 128:
        raise ValueError('Catalog must contain 1..128 recipes')
    seen = set()
    for item in recipes:
        if not isinstance(item, dict) or not IDENTIFIER.fullmatch(str(item.get('id', ''))):
            raise ValueError('Invalid recipe identifier')
        if item['id'] in seen or not isinstance(item.get('category'),str) or item['category'] not in CATEGORIES:
            raise ValueError('Duplicate recipe or unsupported category')
        seen.add(item['id'])
        if item.get('additional_mod_dependencies') != []:
            raise ValueError('Recipes cannot require additional mods')
        for key in ('title','goal'):
            if not isinstance(item.get(key), str) or not item[key].strip():
                raise ValueError('Recipe needs a title and a concrete goal')
        for key in ('tags','inputs','steps','budget','fallback','lifecycle','not_checked'):
            if (not isinstance(item.get(key), list) or not item[key]
                    or len(item[key]) > 32 or any(not isinstance(s, str) or not s.strip() for s in item[key])):
                raise ValueError('Recipe method fields must be nonempty bounded string arrays')
        refs = item.get('entrypoints')
        if not isinstance(refs, list) or not 1 <= len(refs) <= 16:
            raise ValueError('Recipe must cite 1..16 source entrypoints')
        for ref in refs:
            if (not isinstance(ref, dict) or set(ref) != {'path','symbol','sha256'}
                    or not isinstance(ref['symbol'], str) or not ref['symbol'].strip()
                    or not isinstance(ref['sha256'], str) or not re.fullmatch('[0-9a-f]{64}',ref['sha256'])):
                raise ValueError('Recipe source needs path, symbol and byte SHA-256')
            _relative(root, ref['path'])
    return root, data, hashlib.sha256(raw).hexdigest(), expected


def _freshness(root, recipes):
    records = {}
    for item in recipes:
        for ref in item['entrypoints']:
            identity = (ref['path'],ref['sha256'])
            if identity in records:
                continue
            if len(records) >= 64:
                raise ValueError('Narrow selection to at most 64 source snapshots')
            path = _relative(root, ref['path'])
            if not path.is_file():
                state, digest = 'missing', None
            else:
                digest = hashlib.sha256(_read(path, MAX_SOURCE)).hexdigest()
                state = 'matches_snapshot' if digest == ref['sha256'] else 'changed_since_snapshot'
            records[identity] = {'path':ref['path'],'expected_sha256':ref['sha256'],
                                 'actual_sha256':digest,'state':state}
    return list(records.values())


def get_development_library(project_root: Path, profile_path: Path, recipe_id: str | None = None,
                            category: str | None = None, tags: list[str] | None = None,
                            offset=0, limit=10):
    _page([],offset,limit)
    if recipe_id is not None and (not isinstance(recipe_id,str) or not IDENTIFIER.fullmatch(recipe_id)):
        raise ValueError('Invalid recipe_id')
    if category is not None and (not isinstance(category,str) or category not in CATEGORIES):
        raise ValueError('Unknown development category')
    if tags is not None and (not isinstance(tags,list) or len(tags)>8
            or any(not isinstance(t,str) or not 1<=len(t)<=64 for t in tags)):
        raise ValueError('tags must contain at most eight short strings')
    root, data, digest, baseline = _catalog(project_root, profile_path)
    if recipe_id and not any(r['id']==recipe_id for r in data['recipes']):
        raise ValueError('Unknown recipe_id; list the catalog first')
    selected = [r for r in data['recipes'] if (not recipe_id or r['id']==recipe_id)
                and (not category or r['category']==category) and all(t in r['tags'] for t in tags or [])]
    recipe_page = _page(selected,offset,limit)
    sources = _freshness(root,recipe_page['items'])
    return {'status':'partial','summary':f'{len(selected)} matching development recipes; references only, not installed game features.',
            'catalog_sha256':digest,'hash_type':'file_bytes_sha256','baseline':baseline,
            'additional_mod_dependencies':[],'recipes':recipe_page,'source_snapshots':sources,
            'coverage':{'source_scope':'Current recipe page only; source bytes compared, symbols not semantically parsed',
                        'tags_match':'all requested tags, exact case-sensitive match',
                        'game_code_written':False},'not_checked':NOT_CHECKED}


def check_feature_requirements(project_root: Path, profile_path: Path, spec: dict, offset=0, limit=30):
    _page([],offset,limit)
    if not isinstance(spec,dict):
        raise ValueError('spec must be a JSON object')
    _bounded(spec)
    root, data, digest, baseline = _catalog(project_root,profile_path)
    issues = []

    def issue(kind, field, message, severity='error'):
        issues.append({'kind':kind,'field':field,'message':message,'severity':severity})

    fields = {'schema_version','id','category','goal','recipe_ids','inputs','acceptance',
              'additional_mod_dependencies','scope','unknowns'}
    for name in sorted(fields - {'scope','unknowns'} - spec.keys()):
        issue('missing_field',name,'Required contract field is absent; no value was invented')
    for name in sorted(spec.keys()-fields):
        issue('unknown_field',name,'Use inputs/scope for explicit feature details')
    if type(spec.get('schema_version')) is not int or spec.get('schema_version')!=1:
        issue('unsupported_schema','schema_version','Use requirement schema_version 1')
    if not isinstance(spec.get('id'),str) or not IDENTIFIER.fullmatch(spec['id']):
        issue('invalid_id','id','Use a short lower-case development identifier')
    if not isinstance(spec.get('category'),str) or spec['category'] not in CATEGORIES:
        issue('invalid_category','category','Use an existing project profile category')
    if not isinstance(spec.get('goal'),str) or not spec['goal'].strip():
        issue('missing_goal','goal','State the intended observable behavior')
    if spec.get('additional_mod_dependencies')!=[]:
        issue('additional_mod_dependency','additional_mod_dependencies','This project task permits no additional dependency mods')
    known = {r['id']:r for r in data['recipes']}
    ids = spec.get('recipe_ids')
    chosen = []
    if not isinstance(ids,list) or len(ids)>16 or any(not isinstance(v,str) for v in ids):
        issue('invalid_recipes','recipe_ids','Provide at most 16 known recipe IDs; [] is valid for custom work')
    else:
        for value in dict.fromkeys(ids):
            if value not in known:
                issue('unknown_recipe','recipe_ids','Recipe is unavailable: '+value[:96])
            else:
                chosen.append(known[value])
    inputs = spec.get('inputs')
    if not isinstance(inputs,dict) or len(inputs)>64:
        issue('invalid_inputs','inputs','Provide at most 64 named parameters with value and unit')
    else:
        for name,value in inputs.items():
            if not name.strip():
                issue('invalid_parameter_name','inputs','Each parameter needs a nonempty name')
            elif not isinstance(value,dict) or set(value)!={'value','unit'} or not isinstance(value.get('unit'),str) or not value['unit'].strip():
                issue('invalid_parameter','inputs.'+name,'Each input needs value and a nonempty unit (text/none allowed)')
            elif value['value'] is None:
                issue('unresolved_input','inputs.'+name,'Explicit unknown parameter; resolve before the affected implementation', 'warning')
    acceptance = spec.get('acceptance')
    declared, seen = {'pass':0,'fail':0,'not_checked':0},set()
    if not isinstance(acceptance,list) or not 1<=len(acceptance)<=64:
        issue('invalid_acceptance','acceptance','Provide 1..64 trigger/expected/verification contracts')
    else:
        required = {'id','stage','trigger','expected','verification','evidence'}
        for index,row in enumerate(acceptance):
            field='acceptance.'+str(index)
            if not isinstance(row,dict) or set(row)!=required:
                issue('invalid_acceptance_row',field,'Use exactly id/stage/trigger/expected/verification/evidence')
                continue
            if any(not isinstance(row[k],str) or not row[k].strip() for k in required):
                issue('invalid_acceptance_text',field,'Acceptance values must be nonempty text')
                continue
            if row['id'] in seen:
                issue('duplicate_acceptance_id',field,'Acceptance IDs must be unique')
            seen.add(row['id'])
            if row['stage'] not in ('static','native','game') or row['evidence'] not in declared:
                issue('invalid_evidence_stage',field,'Use static/native/game and pass/fail/not_checked')
            else:
                declared[row['evidence']]+=1
    for name in ('scope','unknowns'):
        if name in spec and (not isinstance(spec[name],list) or len(spec[name])>64
                or any(not isinstance(v,str) or not v.strip() for v in spec[name])):
            issue('invalid_optional_list',name,'Optional field must be a bounded nonempty-text array')
    sources = _freshness(root,chosen)
    for source in sources:
        if source['state']!='matches_snapshot':
            issue('stale_recipe_source',source['path'],'Read current source and revise the recipe before using its API', 'warning')
    errors = sum(i['severity']=='error' for i in issues)
    return {'status':'fail' if errors else 'partial',
            'summary':f'Requirement contract: {errors} errors, {len(issues)-errors} warnings; no feature was implemented or accepted.',
            'catalog_sha256':digest,'hash_type':'file_bytes_sha256','baseline':baseline,
            'issues':_page(issues,offset,limit),'error_count':errors,'warning_count':len(issues)-errors,
            'selected_recipes':[r['id'] for r in chosen],'source_snapshots':sources,
            'declared_evidence':declared,'coverage':{'contract_only':True,'caller_evidence_verified':False,
                'units':'Presence and finite JSON values only; no dimensional conversion or artistic scoring',
                'mixed_recipe_categories':'Allowed; caller must trace their combined runtime call chain'},
            'not_checked':NOT_CHECKED}
