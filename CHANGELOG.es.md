# Registro de cambios

Cambios importantes de TrikiVals Creatures. Versión en inglés: [CHANGELOG.md](CHANGELOG.md).

Las versiones son `X.Y.Z-<versión de Minecraft>` y cada una es una release de GitHub (etiqueta `vX.Y.Z-<versión de Minecraft>`):
- **X**: un hito o un sistema nuevo grande.
- **Y**: criaturas o funciones nuevas.
- **Z**: solo arreglos y ajustes pequeños.

Lo nuevo se apunta en *Unreleased* (sin publicar) al fusionarlo en `main`; al publicar una versión pasa a su apartado.

## [Unreleased]

### Cambiado
- Palgaster: modelo nuevo de cubos con 19 animaciones (andar, trotar, correr, galopar, nadar, saltos, encabritarse, llamar, picotear, pastar, tumbarse a descansar, daño y muerte) y texturas nuevas de pelajes y montura; mucho más ligero de dibujar (de unas 17.500 a menos de 1.000 caras).

### Desarrollo
- `bbmodel_to_mesh.py` exporta un `.bbmodel` (cubos, grupos, animaciones y texturas) a los ficheros de malla que dibuja el renderizador del Palgaster.

## [2.0.0-1.21.11] - 2026-12-17

### Añadido
- Sistema de traits: cada criatura se construye con traits reutilizables (piezas de comportamiento), así las criaturas nuevas comparten código ya probado.
- Cría: los DracoPez se reproducen con bayas luminosas; las crías mezclan el tamaño y el color de aletas de sus padres. Los Pejelagartos domesticados se reproducen con conejo.
- Huevos de Pejelagarto: después de criar, un Pejelagarto pone un huevo en la arena; se pueden juntar hasta 4, se agrietan y nace una cría de la variante del padre.
- Traits listos para criaturas futuras (por ahora solo en criaturas de prueba): trepar paredes, volar montado, monturas con silla y asientos, domar montando y almacenamiento en monturas con páginas y mejoras.

### Cambiado
- DracoPez: mucho más ligero de dibujar (de unas 1.200 a menos de 300 caras por pez), así los bancos grandes ya no bajan los FPS.

### Desarrollo
- Comprobación de modelos de Blockbench (`external_res/blockbench/scripts/check_models.py`): los modelos Java y los JSON de bloque se generan a partir de los `.bbmodel` y se comprueban en cada commit y push.
- Flujo de trabajo: `main` solo cambia mediante pull requests; las versiones se etiquetan y publican automáticamente.

## [1.1.1-1.21.11]

- No se apuntaron las novedades de esta versión.

## [1.1.0-1.21.11]

- No se apuntaron las novedades de esta versión.

## [1.0.0-1.21.11]

- Primera versión: Pejelagarto, DracoPez y Palgaster.
