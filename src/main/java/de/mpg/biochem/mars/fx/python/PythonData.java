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

package de.mpg.biochem.mars.fx.python;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.scijava.Context;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.dataformat.smile.SmileFactory;
import com.fasterxml.jackson.dataformat.smile.SmileGenerator;

import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.JsonConvertibleRecord;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.table.MarsTable;

/**
 * The inputs of one run of a Python script. Python asks for the records it
 * needs and gets them as files in a temporary directory, in the format of yama
 * files. The other side of this is the class _Mars in mars_bridge.py.
 *
 * @author Karl Duderstadt
 */
class PythonData {

	/** Size at which an answer is sent even if more records were requested. */
	private static final int MAX_ANSWER_SIZE = 32_000_000;

	/** Raw binary values are much faster to read in Python. */
	private static final JsonFactory SMILE = SmileFactory.builder().disable(
		SmileGenerator.Feature.ENCODE_BINARY_AS_7BIT).build();

	private static final JsonFactory JSON = new JsonFactory();

	private final Path directory;
	private final Map<String, JsonWriter> records = new HashMap<>();
	private final List<Map<String, Object>> inputs = new ArrayList<>();
	private MoleculeArchive<?, ?, ?, ?> archive;

	private interface JsonWriter {

		void write(JsonGenerator generator) throws IOException;
	}

	PythonData(final Path directory) {
		this.directory = directory;
	}

	/**
	 * Adds an input of the script.
	 *
	 * @return false if Python can't use this kind of value, which is None then.
	 */
	boolean add(final String name, final Object value) {
		final Map<String, Object> input = new HashMap<>();
		input.put("name", name);
		inputs.add(input);

		if (value instanceof MoleculeArchive) {
			archive = (MoleculeArchive<?, ?, ?, ?>) value;
			input.put("kind", "archive");
			input.put("type", value.getClass().getName());
		}
		else if (value instanceof Molecule || value instanceof MarsMetadata) {
			input.put("kind", value instanceof Molecule ? "molecule" : "metadata");
			input.put("type", value.getClass().getName());
			records.put(name, ((JsonConvertibleRecord) value)::toJSON);
		}
		else if (value instanceof MarsTable) {
			input.put("kind", "table");
			records.put(name, ((MarsTable) value)::toJSON);
		}
		else {
			final Object plain = value != null && value.getClass().isArray() &&
				value instanceof Object[] ? Arrays.asList((Object[]) value) : value;
			final boolean supported = isPlain(plain);
			input.put("kind", "value");
			input.put("value", supported ? plain : null);
			// Scripts for Groovy and Jython often start with the context.
			return supported || value instanceof Context;
		}
		return true;
	}

	private static boolean isPlain(final Object value) {
		if (value instanceof Collection) return ((Collection<?>) value).stream()
			.allMatch(PythonData::isPlain);
		return value == null || value instanceof String ||
			value instanceof Boolean || value instanceof Number;
	}

	List<Map<String, Object>> getInputs() {
		return inputs;
	}

	/**
	 * Answers a request.
	 *
	 * @param id Number of the request, the name of the file.
	 * @param kind What is requested.
	 * @param names Names of the inputs or UIDs of the records.
	 */
	void answer(final int id, final String kind, final List<String> names)
		throws IOException
	{
		final Path file = directory.resolve(id + ".part");
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
			Files.newOutputStream(file))))
		{
			long size = 0;
			for (final String name : names) {
				final byte[] data = getRecord(kind, name);
				out.writeLong(data == null ? -1 : data.length);
				if (data != null) {
					out.write(data);
					size += data.length;
				}
				if (size > MAX_ANSWER_SIZE) break;
			}
		}
		// Python waits for this file, so it must be complete when it appears.
		Files.move(file, directory.resolve(String.valueOf(id)),
			StandardCopyOption.ATOMIC_MOVE);
	}

	private byte[] getRecord(final String kind, final String name)
		throws IOException
	{
		switch (kind) {
			case "input":
				return toBytes(SMILE, records.get(name));
			case "properties":
				return toBytes(SMILE, archive.properties()::toJSON);
			case "index":
				return toBytes(JSON, "molecule".equals(name) ? this::writeMoleculeIndex
					: this::writeMetadataIndex);
			case "molecule":
				if (!archive.contains(name)) return null;
				final Molecule molecule = archive.get(name);
				return molecule == null ? null : toBytes(SMILE, molecule::toJSON);
			case "metadata":
				if (!archive.containsMetadata(name)) return null;
				final MarsMetadata metadata = archive.getMetadata(name);
				return metadata == null ? null : toBytes(SMILE, metadata::toJSON);
			default:
				throw new IOException("Unknown request " + kind);
		}
	}

	private static byte[] toBytes(final JsonFactory factory,
		final JsonWriter writer) throws IOException
	{
		for (int attempt = 1;; attempt++) {
			final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			try (JsonGenerator generator = factory.createGenerator(bytes)) {
				writer.write(generator);
			}
			catch (final ConcurrentModificationException e) {
				// The user edits the record at this moment.
				if (attempt == 5) throw e;
				continue;
			}
			return bytes.toByteArray();
		}
	}

	private void writeMoleculeIndex(final JsonGenerator generator)
		throws IOException
	{
		generator.writeStartArray();
		for (final String uid : archive.getMoleculeUIDs()) {
			if (!archive.contains(uid)) continue;
			generator.writeStartArray();
			generator.writeString(uid);
			writeTags(generator, archive.getTagSet(uid));
			generator.writeNumber(archive.getChannel(uid));
			generator.writeNumber(archive.getImage(uid));
			generator.writeString(archive.getMetadataUIDforMolecule(uid));
			generator.writeEndArray();
		}
		generator.writeEndArray();
	}

	private void writeMetadataIndex(final JsonGenerator generator)
		throws IOException
	{
		generator.writeStartArray();
		for (final String uid : archive.getMetadataUIDs()) {
			if (!archive.containsMetadata(uid)) continue;
			generator.writeStartArray();
			generator.writeString(uid);
			writeTags(generator, archive.getMetadataTagSet(uid));
			generator.writeEndArray();
		}
		generator.writeEndArray();
	}

	private static void writeTags(final JsonGenerator generator,
		final Set<String> tags) throws IOException
	{
		generator.writeStartArray();
		if (tags != null) for (final String tag : tags)
			generator.writeString(tag);
		generator.writeEndArray();
	}
}
