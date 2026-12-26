# TrikiVals Mods
## DESCRIPCIÓN
Conjunto de mods y herramientas de utilidad para el Survival de TrikiVals_

## CARACTERÍSTICAS
- Minecraft: 1.21.11
- Fabric Loader: 0.18.2 (o superior)
- Fabric API: 0.141.6+1.21.11
- Java: 21 (o superior)

## MODS
### TrikiVals Creatures - v2.0.1
Mod de criaturas con comportamientos y apariciones propios, construidas con un sistema de *Traits* (piezas de comportamiento reutilizables).

| Criatura | Descripción |
| --- | --- |
| **Pejelagarto** | Anfibio domesticable y territorial con mordisco venenoso. Tiene variantes por bioma (llanura, jungla, rosa y arena) y un albino muy raro que escupe. Pone huevos y se le puede sacar veneno con un frasco. |
| **DracoPez** | Pez bioluminiscente con aletas que se pueden teñir. Cada ejemplar tiene su propio tamaño, se puede coger con un cubo y se acerca a quien lleva bayas luminosas. |
| **Palgaster** | Montura con varios pelajes que se puede ensillar y montar. |

### TrikiVals Region Spawning
Mod complementario (necesita TrikiVals Creatures). Si está instalado, las criaturas aparecen por **región y sub-región** (pintadas con la Region Tool) en lugar de por bioma, en todos los mundos. Solo hace falta en el servidor (o en tu juego si juegas solo). Tiene sus propias versiones: [registro de cambios](trikivals-creatures/region-spawning/CHANGELOG.es.md).

## EXTERNAL_RES
Recursos de trabajo que no van dentro del mod:

- **blockbench/**: modelos de Blockbench (`DracoPez.bbmodel`, `pejelagarto.bbmodel`, `pejelagarto_egg_block.bbmodel`). Son el origen de los modelos: el código Java y los JSON de bloque se generan a partir de ellos. Los sonidos de las criaturas están en los recursos del mod.
  - **models.json**: lista de todos los `.bbmodel` y lo que genera cada uno (clase Java del modelo o JSON de bloque), con el presupuesto de caras y los avisos aceptados.
  - **scripts/**:
    - `check_models.py` valida todos los modelos (errores y avisos) y con `--fix` arregla los errores que se pueden arreglar. Lo usan el hook de Claude Code antes de cada commit y la CI en cada push.
    - `group_rotations.py` pasa las rotaciones de los cubos a grupos para que el modelo sea más ligero.
    - `bbmodel_to_java.py` genera `getTexturedModelData()` de la clase Java del modelo a partir del `.bbmodel`.
    - `bbmodel_to_block.py` genera los JSON de modelos de bloque (por ejemplo, las plantillas de huevos).
  - Las reglas para Claude están en `CLAUDE.md` (raíz del repo).
- **benchmark-server/**: herramientas para medir el rendimiento del mod.
  - **bench-mod/**: mod cliente de Fabric (*tvc-bench*) que prepara los escenarios y mide los tiempos de cada frame.
  - **client/**: script de PowerShell que lanza las pruebas en el cliente sin intervención (ver su `README.md`).
  - **scripts/**: scripts de Python para las pruebas del servidor y el análisis de los resultados.

## DESARROLLO
- **`main` es la rama de versiones publicadas**: solo recibe trabajo terminado y probado, siempre mediante pull request (nadie puede hacer push directo).
- El trabajo se hace en ramas `feature/<nombre>` (funciones y criaturas) o `fix/<nombre>` (arreglos). Al terminar se abre la pull request, se comprueba (build y modelos) y se fusiona; GitHub borra la rama.
- **Versiones** `X.Y.Z-<versión de Minecraft>`: X = hito o sistema grande, Y = criaturas o funciones nuevas, Z = solo arreglos. Cada versión es una [release de GitHub](../../releases) con su jar; los cambios están en [CHANGELOG.es.md](CHANGELOG.es.md) ([English](CHANGELOG.md)).
- Las reglas completas (también para Claude) están en `CLAUDE.md`.

## Autores
- jordihc12
- TrikiVals
