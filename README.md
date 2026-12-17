# TrikiVals Mods
## DESCRIPCIÓN
Conjunto de mods y herramientas de utilidad para el Survival de TrikiVals_

## CARACTERÍSTICAS
- Minecraft: 1.21.11
- Fabric Loader: 0.18.2 (o superior)
- Fabric API: 0.139.4+1.21.11
- Java: 21 (o superior)

## MODS
### TrikiVals Creatures - v1.1.1
Mod de criaturas con comportamientos y apariciones propios, construidas con un sistema de *Traits* (piezas de comportamiento reutilizables).

| Criatura | Descripción |
| --- | --- |
| **Pejelagarto** | Anfibio domesticable y territorial con mordisco venenoso. Tiene variantes por bioma (llanura, jungla, rosa y arena) y un albino muy raro que escupe. Pone huevos y se le puede sacar veneno con un frasco. |
| **DracoPez** | Pez bioluminiscente con aletas que se pueden teñir. Cada ejemplar tiene su propio tamaño, se puede coger con un cubo y se acerca a quien lleva bayas luminosas. |
| **Palgaster** | Montura con varios pelajes que se puede ensillar y montar. |

## EXTERNAL_RES
Recursos de trabajo que no van dentro del mod:

- **blockbench/**: modelos de Blockbench (`DracoPez.bbmodel`, `Palgaster.bbmodel`, `pejelagarto.bbmodel`, `pejelagartoalbino.bbmodel`, `pejelagarto_egg_block.bbmodel`). Los sonidos de las criaturas están en los recursos del mod.
  - **scripts/**: `bbmodel_to_java.py` exporta un `.bbmodel` a la clase Java del modelo; `group_rotations.py` pasa las rotaciones de los cubos a grupos para que el modelo sea más ligero; `bbmodel_to_mesh.py` exporta un `.bbmodel` (cubos, grupos, animaciones y texturas) a los ficheros `.mesh`/`.anim` que dibuja el renderizador del Palgaster:
    `python bbmodel_to_mesh.py Palgaster.bbmodel <assets>/models/entity palgaster --textures <assets>/textures/entity/palgaster --coat-prefix criatura_skin_ --saddle criatura_montura.png`
- **benchmark-server/**: herramientas para medir el rendimiento del mod.
  - **bench-mod/**: mod cliente de Fabric (*tvc-bench*) que prepara los escenarios y mide los tiempos de cada frame.
  - **client/**: script de PowerShell que lanza las pruebas en el cliente sin intervención (ver su `README.md`).
  - **scripts/**: scripts de Python para las pruebas del servidor y el análisis de los resultados.

## Autores
- jordihc12
- TrikiVals
