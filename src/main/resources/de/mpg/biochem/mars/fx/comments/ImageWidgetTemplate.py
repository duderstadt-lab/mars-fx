#@ MoleculeArchive archive
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import seaborn as sns

# Replace this with the data you want to show. For example, molecule.table is a
# pandas DataFrame and molecule.parameters a dictionary.
rows = [len(molecule.table) for molecule in archive]

fig, ax = plt.subplots(figsize=(5, 3))
sns.histplot(rows, ax=ax)
ax.set(xlabel="Table rows", ylabel="Molecules")
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)