#@ MoleculeArchive archive
#@ MarsMetadata marsMetadata
#@OUTPUT String text

long count = archive.getMoleculeUIDs().stream()
	.filter { uid -> archive.getMetadataUIDforMolecule(uid) == marsMetadata.getUID() }.count()

text = """${marsMetadata.getUID()}
Tags: ${marsMetadata.getTags().join(", ")}
Molecules: ${count}""".toString()
