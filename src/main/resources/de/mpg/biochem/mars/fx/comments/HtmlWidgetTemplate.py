#@ MoleculeArchive archive
#@OUTPUT String html

import pandas as pd

# Replace this with what you want to show, for example text or a table.
rows = [
    {"Metadata": metadata.uid, "Tags": ", ".join(metadata.tags)}
    for metadata in archive.metadata
]

html = f"<p>{len(archive)} molecules</p>" + pd.DataFrame(rows).to_html(index=False)
