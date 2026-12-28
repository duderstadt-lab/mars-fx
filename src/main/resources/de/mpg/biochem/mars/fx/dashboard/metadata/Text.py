#@ MoleculeArchive archive
#@ MarsMetadata marsMetadata
#@OUTPUT String text

# The molecules of this metadata record, without reading the others
uids = [
    uid
    for uid in archive.molecule_uids()
    if archive.molecule_metadata_uid(uid) == marsMetadata.uid
]

text = f"""{marsMetadata.uid}
Microscope: {marsMetadata.microscope}
Directory: {marsMetadata.source_directory}
Tags: {", ".join(marsMetadata.tags) or "none"}
Molecules: {len(uids)}"""
