#@ MoleculeArchive archive
#@ Float width
#@ Float height
#@OUTPUT String imgsrc

import marspylib as mars
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd

x = {{x}}
y = {{y}}
other_x = {{other_x}}
other = {{other}}  # A second column, or None
other_start = {{other_start}}  # The second column starts at its own 0
region = {{region}}  # Only this region. None for whole tracks.
tag = {{tag}}  # Only molecules with this tag. None for all molecules.
from_start = {{from_start}}  # Tracks start at 0
same_direction = {{same_direction}}  # Turns tracks that go down, if they start at 0
highlight = {{highlight}}  # "average", "longest" or "nothing"
max_tracks = 200

uids = [uid for uid in archive.molecule_uids() if tag is None or archive.molecule_has_tag(uid, tag)]
if len(uids) > max_tracks:
    uids = [uids[i * len(uids) // max_tracks] for i in range(max_tracks)]


def place(track, x_start, y_start):
    """Moves a track so that x_start begins at x = 0 and y_start at y = 0."""
    if not from_start:
        return track
    x0 = x_start.x.min()
    y0 = y_start.y[y_start.x.idxmin()]
    turn = same_direction and len(y_start) > 1 and np.polyfit(y_start.x, y_start.y, 1)[0] < 0
    return pd.DataFrame({"x": track.x - x0, "y": (track.y - y0) * (-1 if turn else 1)})


main_tracks, other_tracks = [], []
for uid in uids:
    molecule = archive[uid]
    tracks = [track for track in archive.tracks(molecule, x, y, region) if len(track)]
    main_tracks += [place(track, track, track) for track in tracks]
    if other is not None and tracks:
        # Stays where it is relative to the main track.
        other_tracks += [
            place(track, tracks[0], track if other_start else tracks[0])
            for track in archive.tracks(molecule, other_x, other, region)
            if len(track)
        ]

fig, ax = plt.subplots(figsize=(width, height))
for tracks, color in ((main_tracks, "tab:blue"), (other_tracks, "tab:orange")):
    for track in tracks:
        ax.plot(track.x, track.y, color=color, alpha=0.25, linewidth=0.8)
    if not tracks:
        continue
    if highlight == "average":
        data = pd.concat(tracks, ignore_index=True)
        # Measured times differ between molecules, so then average small ranges.
        whole = (data.x == data.x.round()).all() or data.x.nunique() == 1
        ranges = data.x if whole else pd.cut(data.x, 50)
        groups = data.groupby(ranges.rename("range"), observed=True)
        average = groups.mean()
        # Only where at least a fifth of the tracks are still there
        fewest = max(1 if len(tracks) < 10 else 3, len(tracks) / 5)
        present = [sum(t.x.min() <= value <= t.x.max() for t in tracks) for value in average.x]
        average = average[np.array(present) >= fewest]
        ax.plot(average.x, average.y, color=color, linewidth=2.5)
    elif highlight == "longest":
        track = max(tracks, key=lambda track: np.ptp(track.x))
        ax.plot(track.x, track.y, color=color, linewidth=2.5)
ax.set(
    xlabel=x + (" from start" if from_start else ""),
    ylabel=y + (" from start" if from_start else ""),
)
fig.tight_layout()

imgsrc = mars.figure_to_imgsrc(fig)
