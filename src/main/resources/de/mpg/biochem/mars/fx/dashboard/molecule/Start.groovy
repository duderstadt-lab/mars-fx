#@ MoleculeArchive archive
#@ Molecule molecule
#@OUTPUT String text

text = """${molecule.getUID()}
Tags: ${molecule.getTags().join(", ")}
Table rows: ${molecule.getTable().getRowCount()}
Parameters: ${molecule.getParameters()}""".toString()
