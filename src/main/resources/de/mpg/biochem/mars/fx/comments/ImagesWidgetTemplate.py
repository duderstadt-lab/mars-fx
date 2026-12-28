#@ MoleculeArchive archive
#@OUTPUT String[] imgsrcs

import marspylib as mars
import matplotlib.pyplot as plt
import seaborn as sns

# Replace this with the data you want to show. This makes one image for each
# metadata record.
rows = {metadata.uid: [] for metadata in archive.metadata}
for molecule in archive:
    rows.setdefault(molecule.metadata_uid, []).append(len(molecule.table))

imgsrcs = []
for uid, values in rows.items():
    fig, ax = plt.subplots(figsize=(4, 3))
    sns.histplot(values, ax=ax)
    ax.set(xlabel="Table rows", ylabel="Molecules", title=uid)
    fig.tight_layout()
    imgsrcs.append(mars.figure_to_imgsrc(fig))
