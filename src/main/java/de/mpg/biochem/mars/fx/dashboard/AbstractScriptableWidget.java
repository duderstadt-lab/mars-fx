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

import static org.kordamp.ikonli.fontawesome.FontAwesome.BOOK;
import static org.kordamp.ikonli.octicons.Octicons.CODE_16;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.imagej.ops.Initializable;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.IOUtils;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.InlineCssTextArea;
import org.scijava.Context;
import org.scijava.log.LogService;
import org.scijava.module.ModuleException;
import org.scijava.module.ModuleService;
import org.scijava.plugin.Parameter;
import org.scijava.script.ScriptInfo;
import org.scijava.script.ScriptLanguage;
import org.scijava.script.ScriptModule;
import org.scijava.script.ScriptService;

import de.mpg.biochem.mars.fx.editor.MarsScriptEditor;
import de.mpg.biochem.mars.fx.python.PythonException;
import de.mpg.biochem.mars.fx.python.PythonService;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;

public abstract class AbstractScriptableWidget extends AbstractDashboardWidget
	implements Initializable
{

	/** Height of the tabs and margins of a widget. */
	private static final int HEADER_HEIGHT = 65;

	@Parameter
	protected ScriptService scriptService;

	@Parameter
	protected ModuleService moduleService;

	@Parameter
	protected MarsDashboardWidgetService marsDashboardWidgetService;

	@Parameter
	protected LogService log;

	@Parameter
	protected Context context;

	@Parameter
	protected PythonService pythonService;

	protected WidgetLanguage language;
	protected Label langLabel;
	protected ToggleGroup languageGroup;
	protected MarsScriptEditor codeArea;
	protected InlineCssTextArea logArea;

	// The figure of Python widgets as png data url.
	protected String imgsrc;

	// What Groovy and Jython widgets show.
	private Node chart;

	// What Python widgets show.
	private final ImageView imageView = new ImageView();
	private final Label messageLabel = new Label();
	private final StackPane imagePane = new StackPane(imageView, messageLabel);

	// The name of the language in the file a widget was loaded from.
	private String savedLanguage;

	@Override
	public void initialize() {
		super.initialize();

		messageLabel.setWrapText(true);
		messageLabel.setPadding(new Insets(10));
		imageView.setPreserveRatio(true);
		// The same area as the figure size in getFigureWidth and getFigureHeight.
		imageView.fitWidthProperty().bind(rootPane.widthProperty().subtract(2));
		imageView.fitHeightProperty().bind(rootPane.heightProperty().subtract(
			HEADER_HEIGHT));

		// Script Pane
		Tab scriptTab = new Tab();
		scriptTab.setGraphic(ActionUtils.icon(CODE_16, "1.0em"));

		codeArea = new MarsScriptEditor();

		// auto-indent: insert previous line's indents on enter
		final Pattern whiteSpace = Pattern.compile("^\\s+");
		codeArea.addEventHandler(KeyEvent.KEY_PRESSED, KE -> {
			if (KE.getCode() == KeyCode.ENTER) {
				int caretPosition = codeArea.getCaretPosition();
				int currentParagraph = codeArea.getCurrentParagraph();
				Matcher m0 = whiteSpace.matcher(codeArea.getParagraph(currentParagraph -
					1).getSegments().get(0));
				if (m0.find()) Platform.runLater(() -> codeArea.insertText(
					caretPosition, m0.group()));
			}
		});

		BorderPane scriptBorder = new BorderPane();
		scriptBorder.setCenter(new VirtualizedScrollPane<>(codeArea));

		langLabel = new Label();
		langLabel.setPadding(new Insets(5, 5, 5, 5));
		scriptBorder.setTop(langLabel);

		scriptTab.setContent(scriptBorder);
		getTabPane().getTabs().add(scriptTab);

		logArea = new InlineCssTextArea("");
		logArea.getStyleClass().add("log-area");
		logArea.getStyleClass().add("markdown-editor");
		logArea.setEditable(false);
		//logArea.setStyle("-fx-font-family: \"monospace\"; -fx-font-size: 10pt;");

		BorderPane borderPane = new BorderPane();
		borderPane.setCenter(new VirtualizedScrollPane<>(logArea));
		borderPane.setPrefSize(100, 100);
		borderPane.setPadding(new Insets(5, 5, 5, 5));

		Tab logTab = new Tab();
		logTab.setContent(borderPane);
		logTab.setGraphic(ActionUtils.icon(BOOK, "1.0em"));
		getTabPane().getTabs().add(logTab);

		setLanguage(WidgetLanguage.fromPreference(marsDashboardWidgetService
			.getDefaultScriptingLanguage()));
	}

	private void setLanguage(final WidgetLanguage language) {
		this.language = language;
		langLabel.setText(language.getLabel());
		showContent();
	}

	/** Sets the chart that shows the outputs of Groovy and Jython scripts. */
	protected void setChart(final Node icon, final Node chart) {
		this.chart = chart;
		getContentTab().setGraphic(icon);
		showContent();
	}

	private void showContent() {
		setContent(language == WidgetLanguage.PYTHON ? imagePane : chart);
	}

	/** Width of the figures of Python scripts in inches. */
	private float getFigureWidth() {
		return (float) rootPane.getWidth() / 72;
	}

	/** Height of the figures of Python scripts in inches. */
	private float getFigureHeight() {
		return (float) (rootPane.getHeight() - HEADER_HEIGHT) / 72;
	}

	private Map<String, Object> runPython() {
		Platform.runLater(() -> messageLabel.setText(""));
		try {
			return pythonService.run(codeArea.getText(), module -> {
				setScriptInputs(module);
				module.setInput("width", getFigureWidth());
				module.setInput("height", getFigureHeight());
			}, message -> {
				writeToLog(message);
				// Shows the progress of the setup before the first image.
				Platform.runLater(() -> {
					if (imgsrc == null) messageLabel.setText(message);
				});
			});
		}
		catch (PythonException e) {
			writeToLog(e.getMessage());
			Platform.runLater(() -> {
				if (imgsrc == null) messageLabel.setText(e.getSummary() +
					" The log shows the details.");
			});
			return null;
		}
		catch (InterruptedException e) {
			writeToLog("Stopped.");
			Platform.runLater(() -> messageLabel.setText(""));
			return null;
		}
	}

	protected Map<String, Object> runScript() {
		writeToLog(new java.util.Date() + " - Running script... ");

		if (language == WidgetLanguage.PYTHON) return runPython();

		ScriptLanguage lang = scriptService.getLanguageByName(language.getLabel());
		if (lang == null) {
			writeToLog("This version of Fiji can't run " + language.getLabel() +
				" scripts.");
			return null;
		}

		Reader reader = new StringReader(codeArea.getText());

		String scriptName = (language == WidgetLanguage.GROOVY) ? "script.groovy"
			: "script.py";

		ScriptInfo scriptInfo = new ScriptInfo(context, scriptName, reader);
		scriptInfo.setLanguage(lang);

		ScriptModule module = null;
		try {
			module = scriptInfo.createModule();
			context.inject(module);
		}
		catch (ModuleException e) {
			return null;
		}

		// Can these move into the initialize block...

		OutputConsole outputConsole = new OutputConsole(logArea);
		PrintStream outputPS = new PrintStream(outputConsole, true);

		ErrorConsole errorConsole = new ErrorConsole(logArea);
		PrintStream errorPS = new PrintStream(errorConsole, true);

		try {
			Writer outputWriter = new OutputStreamWriter(outputPS, "UTF-8");
			module.setOutputWriter(outputWriter);

			Writer errorWriter = new OutputStreamWriter(errorPS, "UTF-8");
			module.setErrorWriter(errorWriter);

		}
		catch (UnsupportedEncodingException e1) {
			outputPS.close();
			errorPS.close();
			return null;
		}

		setScriptInputs(module);

		try {
			moduleService.run(module, false).get();
		}
		catch (InterruptedException e) {
			return null;
		}
		catch (ExecutionException e) {
			return null;
		}

		if (errorConsole.errorsFound()) return null;

		outputPS.close();
		errorPS.close();

		return module.getOutputs();
	}

	protected abstract void setScriptInputs(ScriptModule module);

	protected void loadScript(String name) throws IOException {
		loadScript(name, null);
	}

	protected void loadScript(String name, String inputParameters)
		throws IOException
	{
		if (language == WidgetLanguage.GROOVY) {
			name += ".groovy";
		}
		else {
			name += ".py";
			if (inputParameters != null) inputParameters = getPythonInputs(
				inputParameters);
		}
		InputStream is = de.mpg.biochem.mars.fx.dashboard.MarsDashboardWidget.class
			.getResourceAsStream(name);
		String scriptTemplate = (inputParameters != null) ? inputParameters +
			IOUtils.toString(is, "UTF-8") : IOUtils.toString(is, "UTF-8");
		is.close();
		codeArea.replaceText(scriptTemplate);
	}

	/** Explains the inputs, because the objects differ from those in Groovy. */
	private static String getPythonInputs(final String inputParameters) {
		String inputs = inputParameters.replace("#@ Context scijavaContext\n", "");
		if (inputs.contains("#@ Molecule molecule")) inputs +=
			"# molecule.table is a pandas DataFrame, molecule.parameters a dictionary\n" +
				"# and molecule.tags a list. Changes are not saved in Mars.\n";
		else if (inputs.contains("#@ MarsMetadata marsMetadata")) inputs +=
			"# marsMetadata.parameters is a dictionary and marsMetadata.tags a list.\n" +
				"# Changes are not saved in Mars.\n";
		else if (inputs.contains("#@ MoleculeArchive archive")) inputs +=
			"# for molecule in archive:\n" +
				"#     molecule.table is a pandas DataFrame, molecule.parameters a\n" +
				"#     dictionary and molecule.tags a list. Changes are not saved in Mars.\n";
		else if (inputs.contains("#@ MarsTable table")) inputs +=
			"# table is a pandas DataFrame. Changes are not saved in Mars.\n";
		return inputs;
	}

	/** Shows the image a Python script made. */
	protected void showImage(final Map<String, Object> outputs) {
		if (!(outputs.get("imgsrc") instanceof String)) {
			writeToLog("required output imgsrc is missing.");
			Platform.runLater(() -> {
				if (imgsrc == null) messageLabel.setText(
					"The output imgsrc of the script is missing.");
			});
			return;
		}
		imgsrc = (String) outputs.get("imgsrc");
		Platform.runLater(this::loadImage);
	}

	private void loadImage() {
		final byte[] bytes = Base64.decodeBase64(imgsrc.substring(imgsrc.indexOf(
			',') + 1));
		imageView.setImage(new Image(new ByteArrayInputStream(bytes)));
		messageLabel.setText("");
	}

	@Override
	protected void createIOMaps() {
		super.createIOMaps();

		setJsonField("Language", jGenerator -> {
			jGenerator.writeStringField("Language", language.getSavedName());
		}, jParser -> {
			savedLanguage = jParser.getText();
			setLanguage(WidgetLanguage.fromSaved(savedLanguage, ""));
		});

		setJsonField("Script", jGenerator -> {
			jGenerator.writeStringField("Script", codeArea.getText());
		}, jParser -> {
			codeArea.replaceText(jParser.getText());
			// The script comes after the language.
			if (savedLanguage != null) setLanguage(WidgetLanguage.fromSaved(
				savedLanguage, codeArea.getText()));
		});

		setJsonField("imgsrc", jGenerator -> {
			if (imgsrc != null) jGenerator.writeStringField("imgsrc", imgsrc);
		}, jParser -> {
			imgsrc = jParser.getText();
			loadImage();
		});
	}

	@Override
	public void close() {
		super.close();
		codeArea.cleanup();
	}

	protected void writeToLog(String message) {
		Platform.runLater(() -> logArea.appendText(message + "\n"));
	}

	class OutputConsole extends OutputStream {

		private InlineCssTextArea logarea;

		public OutputConsole(InlineCssTextArea logarea) {
			this.logarea = logarea;
		}

		@Override
		public void write(int i) throws IOException {
			Platform.runLater(() -> logarea.appendText(String.valueOf((char) i)));
		}
	}

	class ErrorConsole extends OutputStream {

		private InlineCssTextArea logarea;
		private boolean errorsFound = false;

		public ErrorConsole(InlineCssTextArea logarea) {
			this.logarea = logarea;
		}

		@Override
		public void write(int i) throws IOException {
			errorsFound = true;
			Platform.runLater(() -> logarea.appendText(String.valueOf((char) i)));
		}

		public boolean errorsFound() {
			return errorsFound;
		}
	}
}
