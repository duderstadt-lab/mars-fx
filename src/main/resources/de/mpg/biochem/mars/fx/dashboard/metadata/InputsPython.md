`#@ MarsMetadata marsMetadata`: the metadata record that is selected in Mars.

`#@ MoleculeArchive archive`: the archive.

- `for molecule in archive:` goes through all molecules. `len(archive)` is their number and `archive[uid]` is one of them.
- These are fast, because they don't read the molecules: `archive.molecule_uids()`, `archive.molecule_tags(uid)`, `archive.molecule_has_tag(uid, "name")` and `archive.molecule_metadata_uid(uid)`
- `for metadata in archive.metadata:` goes through all metadata records and `archive.get_metadata(uid)` is one of them. They have `uid`, `tags`, `parameters`, `notes`, `microscope` and `source_directory`.
