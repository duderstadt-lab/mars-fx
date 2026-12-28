#@ MoleculeArchive archive
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd

{{settings}}region = {{region}}  # Only this region. None for whole tracks.
tag = {{tag}}  # Only molecules with this tag. None for all molecules.

uids = [uid for uid in archive.molecule_uids() if tag is None or archive.molecule_has_tag(uid, tag)]
{{group_settings}}
# A molecule can have several tracks and belong to several groups.
rows = []
for uid in uids:
    molecule = archive[uid]
    # The time, and whether the track ended before the video did
    pairs = {{pairs}}
    for value, ended in pairs:
        for group in {{groups}}:
            rows.append({"value": value, "ended": ended, "Group": group})
data = pd.DataFrame(rows, columns=["value", "ended", "Group"])
data["value"] = pd.to_numeric(data["value"], errors="coerce")
data = data.dropna()

fig, ax = plt.subplots(figsize=(width, height))
for name, group in data.groupby("Group"):
    # Kaplan-Meier: tracks that last until the end of the video have not ended.
    steps = group.groupby("value")["ended"].agg(["sum", "size"])
    remaining = steps["size"][::-1].cumsum()[::-1]
    survival = (1 - steps["sum"] / remaining).cumprod()
    ax.step([min(0, steps.index[0]), *survival.index], [1, *survival], where="post", label=name)
if data["Group"].nunique() > 1:
    ax.legend()
ax.set(xlabel={{label}}, ylabel="Fraction remaining", ylim=(0, 1.03))
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
