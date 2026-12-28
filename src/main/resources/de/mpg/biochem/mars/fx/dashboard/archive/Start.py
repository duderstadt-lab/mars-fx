#@ MoleculeArchive archive
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import seaborn as sns

# Collect one value for each molecule. Here it is the length of the table. To
# use a parameter, replace it with molecule.parameters.get("name").
values = [len(molecule.table) for molecule in archive]

# Draw the chart
fig, ax = plt.subplots(figsize=(width, height))
sns.histplot(values, ax=ax)
ax.set(xlabel="Table rows", ylabel="Molecules")
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
