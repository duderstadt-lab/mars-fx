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

package de.mpg.biochem.mars.fx.dashboard;

import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The scripting languages of widgets.
 *
 * @author Karl Duderstadt
 */
public enum WidgetLanguage {

	GROOVY("Groovy", "Groovy"),

	/** Runs in a separate process and makes an image of a figure. */
	PYTHON("Python", "Python 3"),

	/** Only for widgets saved by earlier versions, not offered for new ones. */
	JYTHON("Python (Jython)", "Python (Jython)");

	private static final Pattern IMAGE_OUTPUT = Pattern.compile(
		"(?mi)^\\s*#\\s*@\\s*OUTPUT\\b.*\\bimgsrc\\b");

	private final String label;
	private final String savedName;

	WidgetLanguage(final String label, final String savedName) {
		this.label = label;
		this.savedName = savedName;
	}

	/** The name shown to the user. */
	public String getLabel() {
		return label;
	}

	/**
	 * The name in archives and rover files. It isn't "Python" for Python, because
	 * this was the name of Jython in earlier versions.
	 */
	public String getSavedName() {
		return savedName;
	}

	/** The languages for new widgets. */
	public static WidgetLanguage[] getChoices() {
		return new WidgetLanguage[] { GROOVY, PYTHON };
	}

	/**
	 * The language of a saved widget.
	 *
	 * @param name Name from the archive or rover file.
	 * @param script The script of the widget.
	 */
	public static WidgetLanguage fromSaved(final String name,
		final String script)
	{
		// The name of Jython or of Python in the same process, depending on the
		// version of Fiji. Only the latter could make images.
		if ("Python".equals(name)) return IMAGE_OUTPUT.matcher(script).find()
			? PYTHON : JYTHON;
		if ("Python (scyjava)".equals(name)) return PYTHON;
		return Arrays.stream(values()).filter(language -> language.savedName.equals(
			name)).findFirst().orElse(GROOVY);
	}

	/** The language for new widgets from the preferences. */
	public static WidgetLanguage fromPreference(final String name) {
		return name != null && name.startsWith("Python") ? PYTHON : GROOVY;
	}
}
