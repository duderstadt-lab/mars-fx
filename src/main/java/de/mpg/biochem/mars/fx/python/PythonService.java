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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.imagej.ImageJService;

import org.apache.commons.io.IOUtils;
import org.apposed.appose.Appose;
import org.apposed.appose.Environment;
import org.apposed.appose.TaskException;
import org.apposed.appose.util.Environments;
import org.scijava.log.LogService;
import org.scijava.module.ModuleItem;
import org.scijava.plugin.Parameter;
import org.scijava.plugin.Plugin;
import org.scijava.script.ScriptInfo;
import org.scijava.script.ScriptModule;
import org.scijava.service.AbstractService;
import org.scijava.service.Service;

/**
 * Runs the Python scripts of widgets with matplotlib, seaborn and marspylib.
 * The scripts run in a separate process, started with Appose. The Python
 * environment is made by Appose the first time a script runs, which needs an
 * internet connection. The process keeps running, because the imports take a
 * few seconds.
 * <p>
 * Scripts run one after another, because matplotlib has only one current
 * figure.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = Service.class)
public class PythonService extends AbstractService implements ImageJService {

	/**
	 * Name of the folder with the environment. Must change with the packages, so
	 * different versions of Mars don't share a folder.
	 */
	private static final String ENVIRONMENT_NAME = "mars-python-1";

	private static final String PYTHON_VERSION = "3.12";

	/** mars_bridge.py uses internals of marspylib, so test it when changed. */
	private static final String[] PACKAGES = { "appose==0.12.0",
		"marspylib==0.3.0", "numpy==2.3.5", "pandas==2.3.3", "matplotlib==3.10.7",
		"seaborn==0.13.2", "scipy==1.16.3" };

	private static final String SCRIPT_ERROR = "The script has an error.";

	private static final String BRIDGE =
		"/de/mpg/biochem/mars/fx/python/mars_bridge.py";

	private static final String TASK =
		"task.outputs.update(run_mars_script(task, source, script_inputs, " +
			"script_outputs, directory))";

	@Parameter
	private LogService log;

	private final ReentrantLock running = new ReentrantLock(true);

	private final List<Consumer<String>> buildLogs = new CopyOnWriteArrayList<>();

	private CompletableFuture<Environment> environment;

	private volatile org.apposed.appose.Service python;

	/**
	 * Runs a script and returns its outputs. Interrupting the thread stops the
	 * script.
	 *
	 * @param script A Python script with script parameters for the inputs and
	 *          outputs.
	 * @param setInputs Sets the inputs of the script.
	 * @param output Receives what the script prints, without line breaks at the
	 *          end.
	 * @return The outputs of the script by name. Lists for arrays.
	 * @throws PythonException if the script has an error or Python can't start.
	 *           The message is meant for the user.
	 * @throws InterruptedException if the script was stopped.
	 */
	public Map<String, Object> run(final String script,
		final Consumer<ScriptModule> setInputs, final Consumer<String> output)
		throws PythonException, InterruptedException
	{
		Path directory = null;
		try {
			directory = Files.createTempDirectory("mars-python");
			final PythonData data = new PythonData(directory);
			final List<String> outputs = new ArrayList<>();
			readParameters(script, setInputs, output, data, outputs);

			final Environment env = getEnvironment(output);
			running.lockInterruptibly();
			try {
				return run(env, script, data, outputs, directory, output);
			}
			finally {
				running.unlock();
			}
		}
		catch (final IOException e) {
			throw new PythonException("Python could not be started.",
				"Python could not be started: " + e
				.getMessage(), e);
		}
		finally {
			delete(directory);
		}
	}

	private void readParameters(final String script,
		final Consumer<ScriptModule> setInputs, final Consumer<String> output,
		final PythonData data, final List<String> outputs) throws PythonException
	{
		final ScriptModule module;
		try {
			final ScriptInfo info = new ScriptInfo(getContext(), "script.py",
				new StringReader(script));
			info.setReturnValueAppended(false);
			module = new ScriptModule(info);
			setInputs.accept(module);
			for (final ModuleItem<?> item : info.inputs()) {
				Object value = module.getInput(item.getName());
				if (value == null) value = item.getDefaultValue();
				if (!data.add(item.getName(), value)) output.accept("The input " + item
					.getName() + " is None, because Python can't use its type " + item.getType()
						.getSimpleName() + ".");
			}
			for (final ModuleItem<?> item : info.outputs())
				outputs.add(item.getName());
		}
		catch (final RuntimeException e) {
			throw new PythonException(SCRIPT_ERROR, "The #@ lines of the script could not be read: " +
				e.getMessage(), e);
		}
	}

	private Map<String, Object> run(final Environment env, final String script,
		final PythonData data, final List<String> outputs, final Path directory,
		final Consumer<String> output) throws PythonException, IOException,
		InterruptedException
	{
		if (python == null || !python.isAlive()) python = env.python().init(
			getBridge()).start();
		final org.apposed.appose.Service process = python;

		final Map<String, Object> inputs = new HashMap<>();
		inputs.put("source", script);
		inputs.put("script_inputs", data.getInputs());
		inputs.put("script_outputs", outputs);
		inputs.put("directory", directory.toString());

		final org.apposed.appose.Service.Task task = process.task(TASK, inputs);
		task.listen(event -> {
			if ("mars:log".equals(event.message)) output.accept(String.valueOf(
				event.info.get("text")));
			else if ("mars:get".equals(event.message)) answer(process, data,
				event.info, output);
		});

		try {
			task.waitFor();
		}
		catch (final InterruptedException e) {
			// The only way to stop a script that is computing something. The next
			// script starts a new process.
			stop(process);
			throw e;
		}
		catch (final TaskException e) {
			stop(process);
			final List<String> errors = process.errorLines();
			throw new PythonException("Python stopped unexpectedly.",
				"Python stopped unexpectedly: " + e
				.getMessage() + "\n" + String.join("\n", errors.subList(Math.max(0,
					errors.size() - 20), errors.size())), e);
		}

		final Object error = task.outputs.get("error");
		if (error != null) throw new PythonException(SCRIPT_ERROR, error.toString()
			.stripTrailing(), null);
		final Map<String, Object> results = new LinkedHashMap<>();
		((Map<?, ?>) task.outputs.get("outputs")).forEach((name, value) -> results
			.put(name.toString(), value));
		return results;
	}

	@SuppressWarnings("unchecked")
	private void answer(final org.apposed.appose.Service process,
		final PythonData data, final Map<String, Object> request,
		final Consumer<String> output)
	{
		try {
			data.answer(((Number) request.get("id")).intValue(), (String) request.get(
				"kind"), (List<String>) request.get("names"));
		}
		catch (final IOException | RuntimeException e) {
			// Python would wait for the answer forever.
			log.error("Could not send data to Python", e);
			output.accept("Mars could not send the data to Python: " + e);
			process.kill();
		}
	}

	/** Forgets the process, because it can still be alive for a moment. */
	private void stop(final org.apposed.appose.Service process) {
		python = null;
		process.kill();
	}

	private static String getBridge() throws IOException {
		try (InputStream in = PythonService.class.getResourceAsStream(BRIDGE)) {
			return IOUtils.toString(in, StandardCharsets.UTF_8);
		}
	}

	/**
	 * Makes the environment if needed. This goes on if the script that started it
	 * is stopped, so the download doesn't start again with the next one.
	 */
	private Environment getEnvironment(final Consumer<String> output)
		throws PythonException, InterruptedException
	{
		final CompletableFuture<Environment> future;
		synchronized (this) {
			if (environment == null || environment.isCompletedExceptionally()) {
				final CompletableFuture<Environment> newEnvironment =
					new CompletableFuture<>();
				environment = newEnvironment;
				final Thread thread = new Thread(() -> {
					try {
						newEnvironment.complete(buildEnvironment());
					}
					catch (final Throwable e) {
						newEnvironment.completeExceptionally(e);
					}
				}, "Mars Python environment");
				thread.setDaemon(true);
				thread.start();
			}
			future = environment;
		}

		if (!future.isDone()) buildLogs.add(output);
		try {
			return future.get();
		}
		catch (final ExecutionException e) {
			log.error("Could not make the Python environment", e.getCause());
			throw new PythonException("Python could not be set up. This needs an " +
				"internet connection the first time.",
				"The Python environment of Mars could not be made. " +
					"This needs an internet connection the first time.\n" + e.getCause()
						.getMessage(), e.getCause());
		}
		finally {
			buildLogs.remove(output);
		}
	}

	private Environment buildEnvironment() throws Exception {
		final boolean firstTime = !new File(new File(Environments.apposeEnvsDir(),
			ENVIRONMENT_NAME), "appose.json").exists();
		final Consumer<String> output = text -> {
			final String line = text.strip();
			if (firstTime && !line.isEmpty()) buildLogs.forEach(buildLog -> buildLog
				.accept(line));
		};
		output.accept("Setting up Python for Mars. This is only needed once and " +
			"downloads about 70 MB.");
		return Appose.uv().python(PYTHON_VERSION).include(PACKAGES).name(
			ENVIRONMENT_NAME).subscribeOutput(output).subscribeError(output).build();
	}

	private static void delete(final Path directory) {
		if (directory == null) return;
		try (Stream<Path> files = Files.walk(directory)) {
			files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile()
				.delete());
		}
		catch (final IOException e) {
			// Left to the system, like other temporary files.
		}
	}

	@Override
	public void dispose() {
		final org.apposed.appose.Service process = python;
		if (process != null) process.kill();
	}
}
