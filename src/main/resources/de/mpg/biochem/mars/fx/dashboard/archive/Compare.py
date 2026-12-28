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
    pairs = {{pairs}}
    for x, y in pairs:
        for group in {{groups}}:
            rows.append({"x": x, "y": y, "Group": group})
data = pd.DataFrame(rows, columns=["x", "y", "Group"])
for column_name in ("x", "y"):
    data[column_name] = pd.to_numeric(data[column_name], errors="coerce")
data = data.dropna()

fig, ax = plt.subplots(figsize=(width, height))
sns.scatterplot(
    data=data,
    x="x",
    y="y",
    hue="Group",
    legend=data["Group"].nunique() > 1,
    ax=ax,
)
ax.set(xlabel={{x_label}}, ylabel={{y_label}})
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
