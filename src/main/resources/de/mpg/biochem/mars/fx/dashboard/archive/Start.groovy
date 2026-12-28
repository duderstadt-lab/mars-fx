#@ MoleculeArchive archive
#@OUTPUT String text

long tagged = archive.getMoleculeUIDs().stream()
	.filter { uid -> !archive.moleculeTags(uid).isEmpty() }.count()

text = "${archive.getNumberOfMolecules()} molecules, ${tagged} of them have a tag.".toString()
