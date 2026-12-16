package dev.phyce.naturalspeech.macos;

import dev.phyce.naturalspeech.utils.OSValidator;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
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
 * Using xattr, Natural Speech removes the flags from piper and its libraries in order to execute.
 * If piper sits in an extracted Piper folder (it has espeak-ng-data), the whole folder is un-quarantined.
 * Otherwise, or if that folder is the home folder or directly inside it (like ~/Downloads), only piper and the
 * *.dylib files next to it are, so unrelated downloads keep their quarantine.
 * https://opensource.apple.com/source/xnu/xnu-1504.15.3/bsd/sys/xattr.h.auto.html
 */
@Slf4j
public class MacUnquarantine {

	private static final String QUARANTINE_ATTRIBUTE = "com.apple.quarantine";
	// xattr ships with macOS at this path; use it so a different xattr earlier on PATH (pip, Homebrew) isn't picked up
	private static final String SYSTEM_XATTR = "/usr/bin/xattr";
	// every Piper macOS release extracts to a folder holding piper, its libraries and this data folder
	private static final String ESPEAK_DATA_FOLDER = "espeak-ng-data";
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

		// Use the real location, so a symlinked path still un-quarantines the files piper actually loads
		Path piperExe;
		try {
			piperExe = piperExePath.toRealPath();
		} catch (IOException e) {
			piperExe = piperExePath.toAbsolutePath();
		}
		Path piperFolder = piperExe.getParent();
		if (piperFolder == null) {
			log.error("Un-quarantining, but piper has no parent folder: {}", piperExePath);
			return false;
		}

		List<String> arguments = new ArrayList<>();
		if (isPiperFolderSafeToRecurse(piperFolder)) {
			// -r: act on the folder and everything inside it
			// -s: act on symbolic links themselves, so a link can't reach a file outside the folder
			// -d: delete only the quarantine attribute (-c would clear every attribute, which we don't want)
			// With -r, xattr skips files that don't have the attribute, so an already un-quarantined folder exits with 0.
			arguments.add("-r");
			arguments.add("-s");
			arguments.add("-d");
			arguments.add(QUARANTINE_ATTRIBUTE);
			arguments.add(piperFolder.toString());
		}
		else {
			// Only piper and the libraries next to it, whatever versions this Piper build ships with.
			arguments.add("-d");
			arguments.add(QUARANTINE_ATTRIBUTE);
			arguments.add(piperExe.toString());
			arguments.addAll(listLibraries(piperFolder));
		}

		return runXattr(arguments, piperFolder);
	}

	/**
	 * The whole folder is only un-quarantined when it looks like an extracted Piper release,
	 * and never when it is the home folder, a folder above it, or a folder directly in it (Downloads, Desktop, ...).
	 */
	private static boolean isPiperFolderSafeToRecurse(Path piperFolder) {
		if (isHomeOrDirectlyInHome(piperFolder)) {
			log.debug("Un-quarantining only piper and its libraries, {} is the home folder or directly in it.",
				piperFolder);
			return false;
		}

		if (!Files.isDirectory(piperFolder.resolve(ESPEAK_DATA_FOLDER), LinkOption.NOFOLLOW_LINKS)) {
			log.debug("Un-quarantining only piper and its libraries, {} has no {} folder.",
				piperFolder, ESPEAK_DATA_FOLDER);
			return false;
		}

		return true;
	}

	private static boolean isHomeOrDirectlyInHome(Path folder) {
		String homeProperty = System.getProperty("user.home");
		if (homeProperty == null || homeProperty.isEmpty()) {
			return true; // can't tell, so don't recurse
		}

		try {
			Path home = Path.of(homeProperty).toRealPath();
			// the home folder or a folder above it, like /Users or /
			for (Path ancestor = home; ancestor != null; ancestor = ancestor.getParent()) {
				if (Files.isSameFile(ancestor, folder)) return true;
			}
			// a folder directly in the home folder, like ~/Downloads, ~/Desktop (and the default ~/piper)
			Path parent = folder.getParent();
			return parent != null && Files.isSameFile(parent, home);
		} catch (IOException | InvalidPathException e) {
			log.debug("Un-quarantining, could not resolve the home folder {}", homeProperty, e);
			return true; // can't tell, so don't recurse
		}
	}

	private static List<String> listLibraries(Path piperFolder) {
		List<String> libraries = new ArrayList<>();
		try (DirectoryStream<Path> dylibs = Files.newDirectoryStream(piperFolder, "*.dylib")) {
			for (Path dylib : dylibs) {
				// symlinks (libespeak-ng.dylib -> libespeak-ng.1.dylib -> ...) point at files that are listed anyway
				if (Files.isRegularFile(dylib, LinkOption.NOFOLLOW_LINKS)) {
					libraries.add(dylib.toString());
				}
			}
		} catch (IOException e) {
			log.error("Un-quarantining, but could not list the libraries in {}", piperFolder, e);
		}
		return libraries;
	}

	private static boolean runXattr(List<String> arguments, Path piperFolder) {
		String xattrProgram = new File(SYSTEM_XATTR).canExecute() ? SYSTEM_XATTR : "xattr";

		List<String> command = new ArrayList<>();
		command.add(xattrProgram);
		command.addAll(arguments);
		ProcessBuilder xattr = new ProcessBuilder()
			.command(command)
			.redirectErrorStream(true);
		String commandText = String.join(" ", command);

		Process process;
		try {
			process = xattr.start();
		} catch (IOException e) {
			log.error("Un-quarantining, but could not run {}", commandText, e);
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
				log.error("Un-quarantining, but {} did not finish within {} seconds.", commandText,
					XATTR_TIMEOUT_SECONDS);
				return false;
			}
			outputReader.join(TimeUnit.SECONDS.toMillis(1));
		} catch (InterruptedException e) {
			process.destroyForcibly();
			Thread.currentThread().interrupt();
			log.error("Un-quarantining, but was interrupted while waiting for {}", commandText);
			return false;
		}

		int exitCode = process.exitValue();
		if (exitCode == 0) {
			log.debug("Un-quarantined {}", piperFolder);
			return true;
		}

		// Without -r, xattr reports each file that has no quarantine attribute as "No such xattr" and exits with 1.
		// That is normal on every start after the first one, and nothing was quarantined there, so it is not a failure.
		if (output.onlyMissingAttribute()) {
			log.debug("Un-quarantined {} (some files had no quarantine attribute)", piperFolder);
			return true;
		}

		log.error("Un-quarantining, but {} exited with code {}:\n{}", commandText, exitCode, output);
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
