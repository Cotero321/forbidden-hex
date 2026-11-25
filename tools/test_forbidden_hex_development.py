"""Meaningful contract, dependency, source freshness and read-only boundaries."""
import copy
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import forbidden_hex_development as dev


class DevelopmentTests(unittest.TestCase):
    def setUp(self):
        base = Path(__file__).resolve().parents[1]/'build/development-qa-tests'
        base.mkdir(parents=True,exist_ok=True)
        self.temp = tempfile.TemporaryDirectory(dir=base)
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.profile = self.root/'profile.json'
        self.baseline = dict(minecraft='1.20.1',loader='Forge',forge='47.4.10',java=17,architectury='9.2.14',geckolib='4.4.9')
        self.profile.write_text(json.dumps({'baseline':self.baseline}),encoding='utf-8')
        self.source = self.root/'src/Existing.java'
        self.source.parent.mkdir()
        self.source.write_text('class Existing {}\n',encoding='utf-8')
        self.recipe = dict(id='vfx.ring',category='vfx',title='环带',goal='Reuse the existing ring',
            tags=['ring','geometry'],inputs=['World anchor in blocks'],steps=['Use the existing API'],
            budget=['Explicit geometry count, not GPU time'],fallback=['Vanilla emissive'],
            lifecycle=['Clear at world change'],not_checked=['Runtime and appearance'],
            additional_mod_dependencies=[],entrypoints=[dict(path='src/Existing.java',symbol='Existing',
                sha256=hashlib.sha256(self.source.read_bytes()).hexdigest())])
        other = copy.deepcopy(self.recipe)
        other.update(id='code.lifecycle',category='code',tags=['lifecycle'])
        self.catalog = dict(schema_version=1,baseline=copy.deepcopy(self.baseline),additional_mod_dependencies=[],recipes=[self.recipe,other])
        self.catalog_path=self.root/dev.CATALOG
        self.catalog_path.parent.mkdir(parents=True)
        self.save_catalog()
        self.spec = dict(schema_version=1,id='feature.test',category='vfx',goal='A visible ring',
            recipe_ids=['vfx.ring'],inputs={'radius':{'value':1.5,'unit':'blocks'}},additional_mod_dependencies=[],
            acceptance=[dict(id='ring-load',stage='game',trigger='Enter the test world',
                expected='Ring remains visible',verification='Inspect world in vanilla fallback',evidence='not_checked')])

    def save_catalog(self):
        self.catalog_path.write_text(json.dumps(self.catalog,ensure_ascii=False),encoding='utf-8')

    def library(self,**kwargs):
        return dev.get_development_library(self.root,self.profile,**kwargs)

    def requirements(self,spec=None,**kwargs):
        return dev.check_feature_requirements(self.root,self.profile,self.spec if spec is None else spec,**kwargs)

    def test_library_filter_page_and_no_file_changes(self):
        before={str(p):p.read_bytes() for p in self.root.rglob('*') if p.is_file()}
        result=self.library(limit=1)
        self.assertEqual('partial',result['status'])
        self.assertEqual(2,result['recipes']['total_count'])
        self.assertTrue(result['recipes']['has_more'])
        self.assertEqual('matches_snapshot',result['source_snapshots'][0]['state'])
        self.assertEqual(['vfx.ring'],[r['id'] for r in self.library(tags=['ring'])['recipes']['items']])
        self.assertEqual(['code.lifecycle'],[r['id'] for r in self.library(category='code')['recipes']['items']])
        self.assertEqual([],self.library(tags=['unknown'])['recipes']['items'])
        self.assertEqual(before,{str(p):p.read_bytes() for p in self.root.rglob('*') if p.is_file()})

    def test_changed_or_missing_source_is_explicit(self):
        self.source.write_text('class Changed {}',encoding='utf-8')
        self.assertEqual('changed_since_snapshot',self.library(recipe_id='vfx.ring')['source_snapshots'][0]['state'])
        result=self.requirements()
        self.assertEqual('partial',result['status'])
        self.assertEqual('stale_recipe_source',result['issues']['items'][0]['kind'])
        self.source.unlink()
        self.assertEqual('missing',self.library(recipe_id='vfx.ring')['source_snapshots'][0]['state'])

    def test_filters_and_pagination_reject_bad_arguments(self):
        for args in [{'recipe_id':'unknown'}, {'category':'neoforge'}, {'category':[]}, {'tags':[True]},
                     {'tags':['x']*9}, {'offset':True}, {'limit':0}]:
            with self.subTest(args=args),self.assertRaises(ValueError): self.library(**args)

    def test_catalog_and_recipe_additional_mods_rejected(self):
        for place in ['catalog','recipe']:
            with self.subTest(place=place):
                target=self.catalog if place=='catalog' else self.catalog['recipes'][0]
                target['additional_mod_dependencies']=['external_vfx_mod']
                self.save_catalog()
                with self.assertRaises(ValueError): self.library()
                target['additional_mod_dependencies']=[]

    def test_duplicate_recipe_wrong_baseline_and_malformed_source(self):
        original=copy.deepcopy(self.catalog)
        for change in ['duplicate','baseline','hash']:
            self.catalog=copy.deepcopy(original)
            if change=='duplicate': self.catalog['recipes'].append(self.catalog['recipes'][0])
            elif change=='baseline': self.catalog['baseline']['minecraft']='1.21'
            else: self.catalog['recipes'][0]['entrypoints'][0]['sha256']='bad'
            self.save_catalog()
            with self.subTest(change=change),self.assertRaises(ValueError): self.library()

    def test_profile_and_source_paths_cannot_escape(self):
        outside=self.root.parent/'outside-profile.json'
        outside.write_bytes(self.profile.read_bytes())
        self.addCleanup(lambda:outside.unlink(missing_ok=True))
        with self.assertRaises(ValueError): dev.get_development_library(self.root,outside)
        for value in ['../outside.java','C:/Windows/win.ini','E:relative.java']:
            self.catalog['recipes'][0]['entrypoints'][0]['path']=value
            self.save_catalog()
            with self.subTest(value=value),self.assertRaises(ValueError): self.library()

    def test_json_duplicate_nonfinite_and_depth_bounds(self):
        for raw in [b'{"schema_version":1,"schema_version":1}',b'{"a":NaN}',b'{"a":1e999}',
                    b'{"a":'+b'['*17+b'0'+b']'*17+b'}']:
            self.catalog_path.write_bytes(raw)
            with self.subTest(raw=raw[:30]),self.assertRaises(ValueError): self.library()

    def test_source_and_catalog_byte_bounds(self):
        with patch.object(dev,'MAX_CATALOG',10),self.assertRaises(ValueError): self.library()
        with patch.object(dev,'MAX_SOURCE',5),self.assertRaises(ValueError): self.library()

    def test_absent_baseline_cannot_match_two_missing_values(self):
        self.catalog['baseline'].pop('forge')
        self.save_catalog()
        baseline=dict(self.baseline)
        baseline.pop('forge')
        self.profile.write_text(json.dumps({'baseline':baseline}),encoding='utf-8')
        with self.assertRaises(ValueError): self.library()

    def test_cli_rejects_duplicate_dependency_keys_and_deep_requests(self):
        script=Path(__file__).with_name('forbidden_hex_qa.py')
        duplicate=json.dumps(self.spec).replace('"additional_mod_dependencies": []',
            '"additional_mod_dependencies": ["photon"], "additional_mod_dependencies": []')
        payloads=[('{"spec":'+duplicate+'}').encode('utf-8'),
                  b'{"spec":'+b'['*32+b'0'+b']'*32+b'}']
        for payload in payloads:
            result=subprocess.run([sys.executable,'-B','-X','utf8',str(script),'--project-root',str(self.root),
                '--profile',str(self.profile),'requirements'],input=payload,capture_output=True,timeout=10)
            with self.subTest(payload=payload[:30]):
                self.assertEqual(2,result.returncode,result.stderr.decode('utf-8'))
                self.assertEqual('error',json.loads(result.stdout)['status'])
        result=subprocess.run([sys.executable,'-B','-X','utf8',str(script),'--project-root',str(self.root),
            '--profile',str(self.profile),'requirements'],input=json.dumps({'spec':self.spec}).encode('utf-8'),
            capture_output=True,timeout=10)
        self.assertEqual(0,result.returncode,result.stderr.decode('utf-8'))
        self.assertEqual('partial',json.loads(result.stdout)['status'])

    def test_valid_contract_does_not_verify_declared_success(self):
        self.spec['acceptance'][0]['evidence']='pass'
        result=self.requirements()
        self.assertEqual('partial',result['status'])
        self.assertEqual(0,result['error_count'])
        self.assertEqual(1,result['declared_evidence']['pass'])
        self.assertFalse(result['coverage']['caller_evidence_verified'])

    def test_additional_mod_proposal_fails_without_installing(self):
        self.spec['additional_mod_dependencies']=['photon']
        result=self.requirements()
        self.assertEqual('fail',result['status'])
        self.assertIn('additional_mod_dependency',{i['kind'] for i in result['issues']['items']})

    def test_unknown_input_is_warning_and_custom_recipe_is_allowed(self):
        self.spec['recipe_ids']=[]
        self.spec['inputs']['radius']['value']=None
        result=self.requirements()
        self.assertEqual('partial',result['status'])
        self.assertEqual(0,result['error_count'])
        self.assertEqual(1,result['warning_count'])
        self.assertEqual('unresolved_input',result['issues']['items'][0]['kind'])

    def test_mixed_categories_use_actual_known_recipes(self):
        self.spec['recipe_ids']=['vfx.ring','code.lifecycle']
        self.assertEqual(0,self.requirements()['error_count'])

    def test_missing_fields_and_unknown_recipe_are_not_silently_filled(self):
        self.assertEqual('fail',self.requirements({})['status'])
        self.spec['recipe_ids']=['vfx.does_not_exist']
        self.assertIn('unknown_recipe',{i['kind'] for i in self.requirements()['issues']['items']})

    def test_acceptance_requires_trigger_expectation_and_method(self):
        for bad in [{}, {'expected':''}, {'stage':'menu_smoke'}, {'evidence':'automatic_pass'}]:
            spec=copy.deepcopy(self.spec)
            if bad: spec['acceptance'][0].update(bad)
            else: spec['acceptance'][0].pop('verification')
            with self.subTest(bad=bad): self.assertEqual('fail',self.requirements(spec)['status'])
        self.spec['acceptance'].append(copy.deepcopy(self.spec['acceptance'][0]))
        self.assertEqual('fail',self.requirements()['status'])

    def test_invalid_spec_types_unknown_fields_and_nonfinite(self):
        for key,value in [('schema_version',True),('category',[]),('recipe_ids',[True]),('inputs',[]),
                          ('inputs',{'radius':{'value':1,'unit':''}})]:
            spec=copy.deepcopy(self.spec)
            spec[key]=value
            with self.subTest(key=key,value=value): self.assertEqual('fail',self.requirements(spec)['status'])
        self.spec['unexpected']='not executed'
        self.assertEqual('fail',self.requirements()['status'])
        self.spec['inputs']['radius']['value']=float('nan')
        with self.assertRaises(ValueError): self.requirements()

    def test_empty_parameter_names_cannot_look_complete(self):
        for name in ['', '   ']:
            self.spec['inputs']={name:{'value':1,'unit':'blocks'}}
            result=self.requirements()
            with self.subTest(name=name):
                self.assertEqual('fail',result['status'])
                self.assertIn('invalid_parameter_name',{i['kind'] for i in result['issues']['items']})


if __name__=='__main__':
    unittest.main(verbosity=2)
