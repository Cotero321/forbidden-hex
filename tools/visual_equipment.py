import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSET_ROOT = 'resources/assets/forbidden_hex'
MAIN = ROOT / 'src/main' / ASSET_ROOT
GENERATED = ROOT / 'src/generated' / ASSET_ROOT
MANUAL_MODELS = (
    'forbidden_hex_witch_oven_textured', 'forbidden_hex_witch_oven_textured_on',
    *(f'forbidden_hex_crucible_textured_{level}' for level in range(4)),
    'forbidden_hex_inscription_table', 'armor_forge', 'armor_forge_lit',
    'chimera_furnace', 'familiar_workbench', 'familiar_workbench_lit',
    'source_transmutation_furnace', 'source_transmutation_furnace_lit',
    'life_furnace', 'activation_infuser', 'activation_infuser_lit',
    'biomass_converter', 'biomass_converter_lit',
    'familiar_refitter',
)
ALCHEMY_MODELS = tuple('forbidden_hex_' + name for name in (
    'manual_crusher', 'source_crusher', 'distiller', 'source_distiller',
))
# Remade as non-full-block models with 16x16 textures (pixel density matches vanilla).
# Models not listed here keep the 32x32 equipment texture rule.
REMADE_MODELS = frozenset((
    'armor_forge', 'armor_forge_lit',
    'familiar_workbench', 'familiar_workbench_lit',
    'chimera_furnace',
    'familiar_refitter',
    'life_furnace',
    'source_transmutation_furnace', 'source_transmutation_furnace_lit',
    'activation_infuser', 'activation_infuser_lit',
    'biomass_converter', 'biomass_converter_lit',
))


def expected_size(name):
    return (16, 16) if name in REMADE_MODELS else (32, 32)


def verify():
    textures = set()
    for asset_root, names in ((MAIN, MANUAL_MODELS), (GENERATED, ALCHEMY_MODELS)):
        for name in names:
            model = json.loads((asset_root / 'models/block' / f'{name}.json').read_text(encoding='utf-8'))
            for ref in model['textures'].values():
                namespace, asset = ref.split(':', 1)
                if namespace != 'forbidden_hex' or not asset.startswith('block/'):
                    raise ValueError(f'{name}: unexpected texture {ref}')
                rel = Path('textures') / f'{asset}.png'
                if (GENERATED / rel).exists():
                    raise ValueError(f'{name}: generated texture duplicates manual source {rel}')
                with Image.open(MAIN / rel) as image:
                    size = expected_size(name)
                    if image.size != size:
                        raise ValueError(f'{name}: expected {size[0]}x{size[1]} for {rel}, found {image.size}')
                    image.verify()
                textures.add(rel)
            for element in model.get('elements', ()):
                for face in element['faces'].values():
                    left, top, right, bottom = face['uv']
                    if not (0 <= left < right <= 16 and 0 <= top < bottom <= 16):
                        raise ValueError(f'{name}: UV outside atlas {face["uv"]}')
    print(f'Checked {len(textures)} equipment textures and {len(MANUAL_MODELS) + len(ALCHEMY_MODELS)} models.')


if __name__ == '__main__':
    verify()
