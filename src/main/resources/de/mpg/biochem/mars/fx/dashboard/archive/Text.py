#@ MoleculeArchive archive
#@OUTPUT String text

uids = list(archive.molecule_uids())
tagged = sum(len(archive.molecule_tags(uid)) > 0 for uid in uids)

text = f"{len(uids)} molecules, {tagged} of them have a tag."
