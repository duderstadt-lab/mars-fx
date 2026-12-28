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

import java.util.List;
import static org.kordamp.ikonli.fontawesome.FontAwesome.BOOK;
import static org.kordamp.ikonli.octicons.Octicons.BEAKER_24;
import static org.kordamp.ikonli.octicons.Octicons.CODE_16;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.imagej.ops.Initializable;

import org.apache.commons.codec.binary.Base64;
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

import de.mpg.biochem.mars.fx.dialogs.AiHelpDialog;
import de.mpg.biochem.mars.fx.dialogs.RoverConfirmationDialog;
import de.mpg.biochem.mars.fx.editor.MarsScriptEditor;
import de.mpg.biochem.mars.fx.python.PythonException;
import de.mpg.biochem.mars.fx.python.PythonService;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tab;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.util.StringConverter;

/**
 * A widget that runs a script and shows what it returns, which can be an image,
 * a table, text or a JavaFX node.
 *
 * @author Karl Duderstadt
 */
public abstract class AbstractScriptableWidget extends AbstractDashboardWidget
	implements Initializable
{

	/** Height of the tabs and margins of a widget. */
	private static final int HEADER_HEIGHT = 65;

	/** All chart types of earlier versions needed a label for the x-axis. */
	private static final Pattern OLD_CHART_OUTPUT = Pattern.compile(
		"(?mi)^\\s*#\\s*@\\s*OUTPUT\\s+String\\s+xlabel\\b");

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
	protected ComboBox<WidgetLanguage> languageBox;
	private final MenuButton examplesButton = new MenuButton("Examples");
	protected MarsScriptEditor codeArea;
	protected InlineCssTextArea logArea;

	// The figure of Python widgets as png data url.
	protected String imgsrc;

	private final ImageView imageView = new ImageView();
	private final Label messageLabel = new Label();
	private final StackPane contentPane = new StackPane(imageView, messageLabel);

	// The last script that wasn't written by the user.
	private String template;

	// The error of the last run or null.
	private volatile String error;

	private boolean updatingLanguage;

	// The name of the language in the file a widget was loaded from.
	private String savedLanguage;

	@Override
	public void initialize() {
		super.initialize();

		messageLabel.setWrapText(true);
		messageLabel.setPadding(new Insets(10));
		messageLabel.setText("Click the refresh button to run the script.");
		messageLabel.setMouseTransparent(true);
		contentPane.setMinSize(0, 0);
		setContent(getIcon(), contentPane);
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

		languageBox = new ComboBox<>();
		languageBox.getItems().setAll(WidgetLanguage.getChoices());
		languageBox.setConverter(new StringConverter<WidgetLanguage>() {

			@Override
			public String toString(final WidgetLanguage value) {
				return value == null ? "" : value.getLabel();
			}

			@Override
			public WidgetLanguage fromString(final String string) {
				return null;
			}
		});
		languageBox.valueProperty().addListener((observable, oldValue, newValue) -> {
			// Later, because this can ask the user and then set the old value again.
			if (!updatingLanguage) Platform.runLater(() -> changeLanguage(newValue));
		});
		Button aiButton = new Button("Help for AI agents");
		aiButton.setTooltip(new Tooltip(
			"Text for an AI assistant that explains how to write a script for this widget"));
		aiButton.setOnAction(e -> new AiHelpDialog(getNode().getScene().getWindow(),
			getInstructions()).showAndWait());
		scriptBorder.setTop(new ToolBar(languageBox, examplesButton, aiButton));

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
		loadExample("Start");

		rootPane.setMinSize(400, 350);
		rootPane.setMaxSize(400, 350);
	}

	private void setLanguage(final WidgetLanguage language) {
		this.language = language;
		updatingLanguage = true;
		if (!languageBox.getItems().contains(language)) languageBox.getItems().add(
			language);
		languageBox.setValue(language);
		updatingLanguage = false;

		examplesButton.getItems().clear();
		// There are no examples for Jython.
		examplesButton.setDisable(language == WidgetLanguage.JYTHON);
		ScriptTemplates.getExamples(getData(), language).forEach((label, name) -> {
			final MenuItem item = new MenuItem(label);
			item.setOnAction(e -> {
				if (mayReplaceScript()) loadExample(name);
			});
			examplesButton.getItems().add(item);
		});
	}

	/** Names of the user for an example. */
	protected Map<String, String> getExampleValues(final String name) {
		return ScriptTemplates.getColumnValues(getDataNames().getOrDefault(
			"Table columns", List.of()));
	}

	/** The user chose a language, which needs a new script. */
	private void changeLanguage(final WidgetLanguage newLanguage) {
		if (newLanguage == language) return;
		if (newLanguage == WidgetLanguage.JYTHON || !mayReplaceScript()) {
			setLanguage(language);
			return;
		}
		marsDashboardWidgetService.setDefaultScriptingLanguage(newLanguage
			.getLabel());
		setLanguage(newLanguage);
		loadExample("Start");
	}

	/** Asks the user if they changed the script. */
	private boolean mayReplaceScript() {
		if (codeArea.getText().isBlank() || codeArea.getText().equals(template))
			return true;
		return new RoverConfirmationDialog(getNode().getScene().getWindow(),
			"Replace your script? Your changes to it will be lost.", "Replace",
			"Cancel").showAndWait().filter(button -> button == ButtonType.OK)
				.isPresent();
	}

	private void loadExample(final String name) {
		template = ScriptTemplates.get(getData(), language, name,
			getExampleValues(name));
		codeArea.replaceText(template);
	}

	/** Replaces the script. */
	public void setScript(final WidgetLanguage language, final String script) {
		setLanguage(language);
		template = script;
		codeArea.replaceText(script);
	}

	/** The instructions for an AI agent to write a script for this widget. */
	String getInstructions() {
		return ScriptTemplates.getInstructions(getData(), language, getDataNames(),
			codeArea.getText(), error);
	}

	/** The kind of data the script has. */
	protected abstract ScriptTemplates.Data getData();

	/** The names in the data by kind, such as "Parameters". */
	protected abstract Map<String, Collection<String>> getDataNames();

	/** The names in an archive for {@link #getDataNames()}. */
	protected static Map<String, Collection<String>> getArchiveNames(
		final MoleculeArchive<?, ?, ?, ?> archive)
	{
		final Map<String, Collection<String>> names = new LinkedHashMap<>();
		if (archive == null) return names;
		names.put("Parameters", new TreeSet<>(archive.properties()
			.getParameterSet()));
		names.put("Table columns", new TreeSet<>(archive.properties()
			.getColumnSet()));
		names.put("Tags", new TreeSet<>(archive.properties().getTagSet()));
		names.put("Regions", new TreeSet<>(archive.properties().getRegionSet()));
		names.put("Positions", new TreeSet<>(archive.properties()
			.getPositionSet()));
		return names;
	}

	@Override
	public void run() {
		error = null;
		final Map<String, Object> outputs = runScript();
		if (outputs != null) show(outputs);
		else if (error != null && language != WidgetLanguage.PYTHON) showMessage(
			"The script has an error. The log shows the details.");
	}

	/** Shows the first output that is something to look at. */
	private void show(final Map<String, Object> outputs) {
		final Object value = outputs.containsKey("imgsrc") ? outputs.get("imgsrc")
			: outputs.values().stream().filter(output -> output instanceof String ||
				output instanceof Node).findFirst().orElse(null);

		if (value instanceof String && ((String) value).startsWith("data:image")) {
			imgsrc = (String) value;
			Platform.runLater(this::loadImage);
			return;
		}
		if (OLD_CHART_OUTPUT.matcher(codeArea.getText()).find()) {
			fail("This script was written for a chart type that Mars no longer has. " +
				"Choose an example, or use \"Help for AI agents\" to have it converted.");
			return;
		}
		if (value == null) {
			fail("The script has no output to show. " + (language ==
				WidgetLanguage.PYTHON ? "Set imgsrc to the image of a figure."
					: "It needs an output with text or a JavaFX node."));
			return;
		}
		imgsrc = null;
		Platform.runLater(() -> {
			if (value instanceof Node) showNode((Node) value);
			else {
				final TextArea text = new TextArea((String) value);
				text.setEditable(false);
				text.setWrapText(true);
				showNode(text);
			}
		});
	}

	private void fail(final String message) {
		error = message;
		writeToLog(message);
		showMessage(message);
	}

	/** Shows a message, unless there still is something from an earlier run. */
	private void showMessage(final String message) {
		Platform.runLater(() -> {
			if (isEmpty()) messageLabel.setText(message);
		});
	}

	private boolean isEmpty() {
		return contentPane.getChildren().contains(imageView) && imageView
			.getImage() == null;
	}

	private void showNode(final Node node) {
		contentPane.getChildren().setAll(node, messageLabel);
		messageLabel.setText("");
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
		try {
			return pythonService.run(codeArea.getText(), module -> {
				setScriptInputs(module);
				module.setInput("width", getFigureWidth());
				module.setInput("height", getFigureHeight());
			}, message -> {
				writeToLog(message);
				// Shows the progress of the setup before the first image.
				showMessage(message);
			});
		}
		catch (PythonException e) {
			writeToLog(e.getMessage());
			showMessage(e.getSummary() + " The log shows the details.");
			error = e.getMessage();
			return null;
		}
		catch (InterruptedException e) {
			writeToLog("Stopped.");
			showMessage("Stopped.");
			return null;
		}
	}

	protected Map<String, Object> runScript() {
		writeToLog(new java.util.Date() + " - Running script... ");

		if (language == WidgetLanguage.PYTHON) return runPython();

		ScriptLanguage lang = scriptService.getLanguageByName(language.getLabel());
		if (lang == null) {
			fail("This version of Fiji can't run " + language.getLabel() +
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

		if (errorConsole.errorsFound()) {
			error = errorConsole.getText();
			return null;
		}

		outputPS.close();
		errorPS.close();

		return module.getOutputs();
	}

	protected abstract void setScriptInputs(ScriptModule module);

	private void loadImage() {
		final byte[] bytes = Base64.decodeBase64(imgsrc.substring(imgsrc.indexOf(
			',') + 1));
		imageView.setImage(new Image(new ByteArrayInputStream(bytes)));
		showNode(imageView);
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
	public Node getIcon() {
		return ActionUtils.icon(BEAKER_24, "1.2em");
	}

	@Override
	public String getLabel() {
		return "Script: make your own chart";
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
		private final StringBuffer text = new StringBuffer();

		public ErrorConsole(InlineCssTextArea logarea) {
			this.logarea = logarea;
		}

		@Override
		public void write(int i) throws IOException {
			errorsFound = true;
			text.append((char) i);
			Platform.runLater(() -> logarea.appendText(String.valueOf((char) i)));
		}

		public String getText() {
			return text.toString();
		}

		public boolean errorsFound() {
			return errorsFound;
		}
	}
}
