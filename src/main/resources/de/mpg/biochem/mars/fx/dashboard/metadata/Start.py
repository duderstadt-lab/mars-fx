#@ MoleculeArchive archive
#@ MarsMetadata marsMetadata
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import seaborn as sns

# The molecules of this metadata record, without reading the others
uids = [
    uid
    for uid in archive.molecule_uids()
    if archive.molecule_metadata_uid(uid) == marsMetadata.uid
]
values = [len(archive[uid].table) for uid in uids]

fig, ax = plt.subplots(figsize=(width, height))
sns.histplot(values, ax=ax)
ax.set(xlabel="Table rows", ylabel="Molecules", title=marsMetadata.uid)
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
