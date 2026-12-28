#@ MoleculeArchive archive
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
import seaborn as sns

{{settings}}region = {{region}}  # Only this region. None for whole tracks.
tag = {{tag}}  # Only molecules with this tag. None for all molecules.

uids = [uid for uid in archive.molecule_uids() if tag is None or archive.molecule_has_tag(uid, tag)]
{{group_settings}}
# A molecule can have several tracks and belong to several groups.
rows = []
for uid in uids:
    molecule = archive[uid]
    for value in {{values}}:
        for group in {{groups}}:
            rows.append({"value": value, "Group": group})
data = pd.DataFrame(rows, columns=["value", "Group"])
data["value"] = pd.to_numeric(data["value"], errors="coerce")
data = data.dropna().sort_values("Group")

fig, ax = plt.subplots(figsize=(width, height))
# Use sns.violinplot instead to see the shape of the distributions.
sns.boxplot(data=data, x="Group", y="value", ax=ax)
ax.set(xlabel="", ylabel={{label}})
ax.tick_params(axis="x", rotation=45)
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
