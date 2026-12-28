#@ MoleculeArchive archive
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd

tag = {{tag}}  # Only molecules with this tag. None for all molecules.
fraction = {{fraction}}  # False for the number of molecules

uids = [uid for uid in archive.molecule_uids() if tag is None or archive.molecule_has_tag(uid, tag)]
{{group_settings}}{{category_settings}}
rows = []
for uid in uids:
    molecule = archive[uid]
    for category in {{categories}}:
        for group in {{groups}}:
            rows.append({"Group": group, "Category": category})
data = pd.DataFrame(rows, columns=["Group", "Category"])

# One row for each group and one column for each category
counts = data.groupby(["Group", "Category"]).size().unstack(fill_value=0)
totals = counts.sum(axis=1)
heights = counts.div(totals, axis=0) if fraction else counts

fig, ax = plt.subplots(figsize=(width, height))
bottom = np.zeros(len(heights))
for name in heights:
    share = counts[name] / totals
    top = bottom + heights[name]
    # The standard error, not for the last part
    errors = np.where(fraction & (share > 0) & (top < 0.9999), np.sqrt(share * (1 - share) / totals), np.nan)
    ax.bar(heights.index, heights[name], width=0.6, bottom=bottom, yerr=errors, capsize=3, label=name)
    bottom = top
ax.set(ylabel="Fraction of molecules" if fraction else "Molecules")
ax.tick_params(axis="x", rotation=45)
ax.legend(fontsize="small")
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
