#@ MoleculeArchive archive
#@ Molecule molecule
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import seaborn as sns

column = {{column_y}}

fig, ax = plt.subplots(figsize=(width, height))
sns.histplot(molecule.table[column].dropna(), ax=ax)
ax.set(xlabel=column, ylabel="Rows")
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
