package dev.phyce.naturalspeech.macos;

import dev.phyce.naturalspeech.utils.OSValidator;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

/**
 * On macOS, browsers, like Chrome/Safari flag themselves with LSFileQuarantineEnabled in the .plist file
 * https://developer.apple.com/documentation/bundleresources/information_property_list/lsfilequarantineenabled
 *
 * For example, here is the flag in the Chromium plist:
 * https://chromium.googlesource.com/chromium/reference_builds/chrome_mac/+/refs/heads/main/Google%20Chrome.app/Contents/Info.plist#320
 *
 * This flag causes all files download by the App to have an extended-file-attribute named com.apple.quarantine
 *
 * Executables and dynamic libraries with this attribute will not be able to link or execute.
 * This is to protect users from opening an executable downloaded by the browser.
 *
 * For Natural Speech, users download the Piper executable through GitHub with the browser, so the executables are
 * flagged with com.apple.quarantine.
 *
 * Using xattr, Natural Speech removes the flags from the piper folder (piper and its libraries) in order to execute.
 * https://opensource.apple.com/source/xnu/xnu-1504.15.3/bsd/sys/xattr.h.auto.html
 */
@Slf4j
public class MacUnquarantine {

	private static final String QUARANTINE_ATTRIBUTE = "com.apple.quarantine";
	// xattr ships with macOS at this path; use it so a different xattr earlier on PATH (pip, Homebrew) isn't picked up
	private static final String SYSTEM_XATTR = "/usr/bin/xattr";
	private static final long XATTR_TIMEOUT_SECONDS = 10;
	private static final int MAX_LOGGED_OUTPUT_LINES = 20;

	/**
	 *
	 * @param piperExePath path to the piper executable (not the folder)
	 * @return Returns if the un-quarantine was successful
	 */
	public static boolean Unquarantine(Path piperExePath) {
		// check if OS is mac
		if (!OSValidator.IS_MAC) {
			log.error("Only MacOS requires un-quarantining.");
			return true; // return true because it's "un-quarantined", as Windows/Linux never needed it.
		}

		// check if the piper path is valid
		if (!piperExePath.toFile().exists()) {
			log.error("Un-quarantining, but path to piper is invalid/does not exist.");
			return false;
		}

		// Un-quarantine the whole piper folder, so the executable and whatever library versions this Piper build
		// ships with are covered, without listing file names.
		Path piperFolder = piperExePath.toAbsolutePath().getParent();
		if (piperFolder == null) {
			log.error("Un-quarantining, but piper has no parent folder: {}", piperExePath);
			return false;
		}

		String xattrProgram = new File(SYSTEM_XATTR).canExecute() ? SYSTEM_XATTR : "xattr";

		// -r: act on the folder and everything inside it
		// -d: delete only the quarantine attribute (-c would clear every attribute, which we don't want)
		// With -r, xattr skips files that don't have the attribute, so an already un-quarantined folder exits with 0.
		ProcessBuilder xattr = new ProcessBuilder()
			.command(xattrProgram, "-r", "-d", QUARANTINE_ATTRIBUTE, piperFolder.toString())
			.redirectErrorStream(true);
		String command = String.join(" ", xattr.command());

		Process process;
		try {
			process = xattr.start();
		} catch (IOException e) {
			log.error("Un-quarantining, but could not run {}", command, e);
			return false;
		}

		// Read the output on its own thread, so a long list of errors can't fill the pipe and stall xattr.
		XattrOutput output = new XattrOutput();
		Thread outputReader = new Thread(() -> output.read(process), "NaturalSpeech MacUnquarantine xattr");
		outputReader.setDaemon(true);
		outputReader.start();

		try {
			if (!process.waitFor(XATTR_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				log.error("Un-quarantining, but {} did not finish within {} seconds.", command, XATTR_TIMEOUT_SECONDS);
				return false;
			}
			outputReader.join(TimeUnit.SECONDS.toMillis(1));
		} catch (InterruptedException e) {
			process.destroyForcibly();
			Thread.currentThread().interrupt();
			log.error("Un-quarantining, but was interrupted while waiting for {}", command);
			return false;
		}

		int exitCode = process.exitValue();
		if (exitCode == 0) {
			log.debug("Un-quarantined {}", piperFolder);
			return true;
		}

		// Some xattr versions report files without the attribute as "No such xattr" and exit with 1.
		// Nothing was quarantined there, so that is not a failure.
		if (output.onlyMissingAttribute()) {
			log.debug("Un-quarantined {} (some files had no quarantine attribute)", piperFolder);
			return true;
		}

		log.error("Un-quarantining, but {} exited with code {}:\n{}", command, exitCode, output);
		return false;
	}

	private static class XattrOutput {
		private final List<String> firstLines = new ArrayList<>();
		private int lineCount = 0;
		private int missingAttributeLines = 0;

		void read(Process process) {
			try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				// keep reading until the end to drain the pipe, only the first lines are kept for the log
				while ((line = reader.readLine()) != null) {
					add(line);
				}
			} catch (IOException e) {
				log.trace("Un-quarantining, stopped reading xattr output", e);
			}
		}

		private synchronized void add(String line) {
			if (line.isBlank()) return;
			lineCount++;
			if (line.contains("No such xattr")) missingAttributeLines++;
			if (firstLines.size() < MAX_LOGGED_OUTPUT_LINES) firstLines.add(line);
		}

		synchronized boolean onlyMissingAttribute() {
			return lineCount > 0 && missingAttributeLines == lineCount;
		}

		@Override
		public synchronized String toString() {
			if (lineCount == 0) return "(no output)";
			String text = String.join("\n", firstLines);
			if (lineCount > firstLines.size()) {
				text += String.format("\n... (%d more lines)", lineCount - firstLines.size());
			}
			return text;
		}
	}
}
