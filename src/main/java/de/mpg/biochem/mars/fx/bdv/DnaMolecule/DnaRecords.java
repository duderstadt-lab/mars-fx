/*-
 * #%L
 * JavaFX GUI for processing single-molecule TIRF and FMT data in the Structure and Dynamics of Molecular Machines research group.
 * %%
 * Copyright (C) 2018 - 2026 Karl Duderstadt
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package de.mpg.biochem.mars.fx.bdv.DnaMolecule;

import java.util.ArrayList;
import java.util.List;

import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.util.LogBuilder;
import de.mpg.biochem.mars.util.MarsMath;
import javafx.application.Platform;

/** Adds DNAs drawn in a viewer to an archive. */
public final class DnaRecords {

	private DnaRecords() {}

	/**
	 * Creates a molecule for each DNA, logs it in the metadata record and selects
	 * the last one.
	 *
	 * @param archive where to add the molecules.
	 * @param metaUID the metadata record the DNAs were drawn on.
	 * @param segments the DNAs, at least one.
	 * @return UID of the last molecule created.
	 */
	public static String create(
		final MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive,
		final String metaUID, final List<DNASegment> segments)
	{
		archive.getWindow().lock();
		final List<String> uids = new ArrayList<>();
		for (DNASegment segment : segments) {
			//Build molecule record with an empty table and the DNA location
			Molecule molecule = archive.createMolecule(MarsMath.getUUID58(),
				new MarsTable("table"));
			molecule.setMetadataUID(metaUID);
			molecule.setImage(archive.getMetadata(metaUID).getImage(0)
				.getImageID());
			molecule.setParameter("Dna_Top_X1", segment.getX1());
			molecule.setParameter("Dna_Top_Y1", segment.getY1());
			molecule.setParameter("Dna_Bottom_X2", segment.getX2());
			molecule.setParameter("Dna_Bottom_Y2", segment.getY2());
			molecule.addTag("Bdv Draw DNA");
			archive.put(molecule);
			uids.add(molecule.getUID());
		}

		LogBuilder builder = new LogBuilder();
		String log = LogBuilder.buildTitleBlock("Bdv Drawn DNA");
		builder.addParameter("Created DnaMolecules", String.join(", ", uids));
		builder.addParameter("Metadata UID", metaUID);
		log += builder.buildParameterList();
		log += "\n" + LogBuilder.endBlock();
		archive.getMetadata(metaUID).logln(log);

		archive.getWindow().unlock();
		final String lastUID = uids.get(uids.size() - 1);
		Platform.runLater(() -> ((AbstractMoleculeArchiveFxFrame<?, ?>) archive
			.getWindow()).getMoleculesTab().setSelectedMolecule(lastUID));
		return lastUID;
	}
}
