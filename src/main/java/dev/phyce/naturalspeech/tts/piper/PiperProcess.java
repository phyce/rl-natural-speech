package dev.phyce.naturalspeech.tts.piper;

import dev.phyce.naturalspeech.errorlog.ErrorSource;
import dev.phyce.naturalspeech.errorlog.PluginErrorLog;
import dev.phyce.naturalspeech.utils.TextUtil;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;


// Renamed from TTSEngine
@Slf4j
public class PiperProcess {
	public static final Pattern piperLogMatcher = Pattern.compile("\\[.+] \\[piper] \\[info] (.+)");
	private static final Pattern piperErrorMatcher = Pattern.compile("\\[.+] \\[piper] \\[(?:error|critical)] (.+)");
	private static final int STDERR_TAIL_LINES = 20;
	private static final long STDERR_DRAIN_MILLIS = 1000;
	@Getter
	private final AtomicBoolean piperLocked;
	// set once stop() is called, so an exit we asked for is not reported as a crash
	@Getter
	private volatile boolean stopRequested = false;
	private final AtomicBoolean failureReported = new AtomicBoolean(false);
	private final ArrayDeque<String> stderrTail = new ArrayDeque<>();
	private final ByteArrayOutputStream streamCapture = new ByteArrayOutputStream();
	private final Path modelPath;
	private final Process process;
	private final BufferedWriter processStdIn;
	private final Thread processStdInThread;
	private final Thread processStdErrThread;

	private PiperProcess(Path piperPath, Path modelPath) throws IOException {
		piperLocked = new AtomicBoolean(false);
		piperLocked.set(false);
		this.modelPath = modelPath;

		ProcessBuilder processBuilder = new ProcessBuilder(
			piperPath.toString(),
			"--model", modelPath.toString(),
			"--output-raw",
			"--json-input"
		);

		process = processBuilder.start();

		processStdIn = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));

		processStdInThread =
			new Thread(this::processStdIn, String.format("[%s] PiperProcess::processStdIn Thread", this));
		processStdInThread.start();
		processStdErrThread =
			new Thread(this::processStdErr, String.format("[%s] PiperProcess::processStdErr Thread", this));
		processStdErrThread.start();

		log.info("{}", processBuilder.command().stream().reduce((a, b) -> a + " " + b).orElse(""));
	}

	@Override
	public String toString() {
		if (process.isAlive()) {return String.format("pid:%s model:%s", process.pid(), modelPath.getFileName());}
		else {return String.format("pid:dead model:%s", modelPath.getFileName());}
	}

	public static PiperProcess start(Path piperPath, Path modelPath) throws IOException {
		return new PiperProcess(piperPath, modelPath);
	}

	public void stop() {
		stopRequested = true;
		piperLocked.set(true);
		processStdErrThread.interrupt();
		processStdInThread.interrupt();

		if (process != null && process.isAlive()) {
			try {
				if (processStdIn != null) processStdIn.close();
			} catch (IOException exception) {
				log.error("{} failed closing processStdIn on stop.", this, exception);
			}
			process.destroy();
		}

	}

	//Capture audio stream
	public void processStdIn() {
		try (InputStream inputStream = process.getInputStream()) {
			byte[] data = new byte[1024];
			int nRead;
			while (!processStdInThread.isInterrupted() && (nRead = inputStream.read(data, 0, data.length)) != -1) {
				synchronized (streamCapture) {
					streamCapture.write(data, 0, nRead);
				}
			}
		} catch (IOException e) {
			log.error("{}: readStdIn threw", this, e);
		}
	}

	public void processStdErr() {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
			String line;
			while (!processStdErrThread.isInterrupted() && (line = reader.readLine()) != null) {
				if (line.endsWith(" sec)")) {
					synchronized (streamCapture) {
						streamCapture.notify();
					}
				}
				else {
					// keep recent output (minus the per-sentence timing lines) for crash reports
					rememberStdErr(line);
				}
				log.trace("[pid:{}-StdErr]: {}", this.getPid(), stripPiperLogPrefix(line));
				reportPiperError(line);
			}
		} catch (IOException e) {
			log.error("{}: readStdErr threw exception", this, e);
		}
	}

	// refactor: inlined the speak(TTSItem) method into one generateAudio function
	public byte[] generateAudio(String text, int piperVoiceID) throws IOException, InterruptedException {
		piperLocked.set(true);
		byte[] audioClip;
		try {
			byte[] result = null;
			boolean valid = false;

			synchronized (streamCapture) {
				streamCapture.reset();
			}

			processStdIn.write(TextUtil.generateJson(text, piperVoiceID));
			processStdIn.newLine();
			processStdIn.flush();

			synchronized (streamCapture) {
				streamCapture.wait();

				if (!valid) {
					result = streamCapture.toByteArray();
				}
			}

			audioClip = result;
		} finally {
			piperLocked.set(false);
		}
		return audioClip;
	}

	private void rememberStdErr(String line) {
		synchronized (stderrTail) {
			if (stderrTail.size() >= STDERR_TAIL_LINES) stderrTail.removeFirst();
			stderrTail.addLast(line);
		}
	}

	private void reportPiperError(String line) {
		Matcher match = piperErrorMatcher.matcher(line);
		if (!match.matches()) return;
		PluginErrorLog.error(ErrorSource.PIPER, "Piper reported an error: " + match.group(1),
			"Model file: " + modelPath + "\nProcess: " + this);
	}

	/**
	 * Claims the right to report this process's failure, so a crash noticed in several places is only reported once.
	 */
	public boolean claimFailureReport() {
		return failureReported.compareAndSet(false, true);
	}

	public String describeExitCode() {
		if (process.isAlive()) return "still running";
		int code = process.exitValue();
		// Windows crash codes (e.g. 0xC0000005) are easier to look up in hex
		return code < 0 || code > 255 ? String.format("exit code %d / 0x%08X", code, code) : "exit code " + code;
	}

	/**
	 * Details for a crash report: model, exit code and the last lines Piper printed.
	 */
	public String describeFailure() {
		if (!process.isAlive()) {
			// let the stderr reader catch the last lines Piper printed before it died
			try {
				processStdErrThread.join(STDERR_DRAIN_MILLIS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}

		StringBuilder details = new StringBuilder()
			.append("Model file: ").append(modelPath)
			.append("\nProcess: pid ").append(process.pid()).append(", ").append(describeExitCode());

		synchronized (stderrTail) {
			if (stderrTail.isEmpty()) {
				details.append("\nPiper printed nothing before stopping.");
			}
			else {
				details.append("\nLast Piper output:");
				for (String line : stderrTail) {
					details.append('\n').append(line);
				}
			}
		}
		return details.toString();
	}

	public boolean isAlive() {
		return process.isAlive();
	}

	public long getPid() {
		return process.pid();
	}

	public CompletableFuture<PiperProcess> onExit() {
		CompletableFuture<PiperProcess> piperOnExit = new CompletableFuture<PiperProcess>();
		process.onExit().thenRun(() -> piperOnExit.complete(this));
		return piperOnExit;
	}

	private static String stripPiperLogPrefix(String piperLog) {
		// [2024-03-08 16:07:17.781] [piper] [info] Real-time factor: 0.45758559656250003 (infer=0.6640698 sec, audio=1.4512471655328798 sec)
		// ->
		// Real-time factor: 0.45758559656250003 (infer=0.6640698 sec, audio=1.4512471655328798 sec)
		Matcher match;
		if ((match = piperLogMatcher.matcher(piperLog)).matches()) {
			return match.group(1);
		}
		else {
			return piperLog;
		}
	}

}