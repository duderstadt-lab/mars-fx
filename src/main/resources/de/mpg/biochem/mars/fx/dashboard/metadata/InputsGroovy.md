`#@ MarsMetadata marsMetadata`: the metadata record that is selected in Mars.

`#@ MoleculeArchive archive`: the archive.

- `archive.molecules()` is a stream of all molecules. `archive.getNumberOfMolecules()` is their number and `archive.get(uid)` is one of them.
- These are fast, because they don't read the molecules: `archive.getMoleculeUIDs()`, `archive.moleculeTags(uid)`, `archive.moleculeHasTag(uid, "name")` and `archive.getMetadataUIDforMolecule(uid)`
- `archive.getMetadataUIDs()` are the metadata records and `archive.getMetadata(uid)` is one of them.
