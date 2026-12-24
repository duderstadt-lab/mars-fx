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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.util.LogBuilder;

/** Adds the DNAs of the ROI Manager to an archive. */
public final class DnaRecords {

	private DnaRecords() {}

	/**
	 * Creates a molecule for each DNA, logs them in the metadata record and
	 * selects the last one. The end with the smaller Y becomes the top.
	 *
	 * @param archive where to add the molecules.
	 * @param metaUID the metadata record of the DNAs.
	 * @param rois the DNAs, at least one.
	 * @return UID of the last molecule created.
	 */
	public static String create(
		final MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive,
		final String metaUID, final List<DnaRoi> rois)
	{
		archive.getWindow().lock();
		final MarsMetadata metadata = archive.getMetadata(metaUID);
		final Map<DnaRoi.Origin, List<DnaRoi>> byOrigin = new LinkedHashMap<>();
		for (DnaRoi roi : rois) {
			//Build molecule record with an empty table and the DNA location
			final Molecule molecule = archive.createMolecule(roi.getUID(),
				new MarsTable("table"));
			molecule.setMetadataUID(metaUID);
			molecule.setImage(metadata.getImage(0).getImageID());
			final DNASegment dna = roi.getSegment();
			final boolean upward = dna.getY1() > dna.getY2();
			molecule.setParameter("Dna_Top_X1", upward ? dna.getX2() : dna.getX1());
			molecule.setParameter("Dna_Top_Y1", upward ? dna.getY2() : dna.getY1());
			molecule.setParameter("Dna_Bottom_X2", upward ? dna.getX1() : dna
				.getX2());
			molecule.setParameter("Dna_Bottom_Y2", upward ? dna.getY1() : dna
				.getY2());
			if (roi.getOrigin().tag != null) molecule.addTag(roi.getOrigin().tag);
			archive.put(molecule);
			byOrigin.computeIfAbsent(roi.getOrigin(), o -> new ArrayList<>()).add(
				roi);
		}
		byOrigin.forEach((origin, dnas) -> metadata.logln(describe(metaUID, origin,
			dnas)));

		archive.getWindow().unlock();
		final String lastUID = rois.get(rois.size() - 1).getUID();
		((AbstractMoleculeArchiveFxFrame<?, ?>) archive.getWindow())
			.showNewMolecules(lastUID);
		return lastUID;
	}

	/** The entry in the log for DNAs that were made in the same way. */
	private static String describe(final String metaUID,
		final DnaRoi.Origin origin, final List<DnaRoi> dnas)
	{
		final LogBuilder builder = new LogBuilder();
		builder.addParameter("Created DnaMolecules", join(dnas.stream()));
		// Those drawn by hand are as the user placed them anyway.
		if (origin != DnaRoi.Origin.DRAWN && dnas.stream().anyMatch(
			DnaRoi::isEdited)) builder.addParameter("Edited by hand", join(dnas
				.stream().filter(DnaRoi::isEdited)));
		builder.addParameter("Metadata UID", metaUID);
		origin.parameters.forEach(builder::addParameter);
		return LogBuilder.buildTitleBlock(origin.title) + builder
			.buildParameterList() + "\n" + LogBuilder.endBlock();
	}

	private static String join(final Stream<DnaRoi> dnas) {
		return dnas.map(DnaRoi::getUID).collect(Collectors.joining(", "));
	}
}
