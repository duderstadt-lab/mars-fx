#@ MoleculeArchive archive
#@ Molecule molecule
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt

x = {{column_x}}
y = {{column_y}}

fig, ax = plt.subplots(figsize=(width, height))
ax.plot(molecule.table[x], molecule.table[y], linewidth=1)
ax.set(xlabel=x, ylabel=y)
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
