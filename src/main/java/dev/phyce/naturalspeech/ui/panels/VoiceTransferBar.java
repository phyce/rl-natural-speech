package dev.phyce.naturalspeech.ui.panels;

import dev.phyce.naturalspeech.configs.VoiceListText;
import dev.phyce.naturalspeech.configs.json.uservoiceconfigs.VoiceConfigDatum;
import dev.phyce.naturalspeech.tts.VoiceManager;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;

/**
 * Import and Export buttons under the Set Voices lists.
 */
@Slf4j
class VoiceTransferBar extends JPanel {

	private static final String EXPORT_TITLE = "Export voices";
	private static final String EXPORT_FILE_NAME = "natural-speech-voices.json";

	private final VoiceManager voiceManager;
	private final ClientThread clientThread;

	VoiceTransferBar(VoiceManager voiceManager, ClientThread clientThread) {
		super(new GridLayout(1, 2, 6, 0));
		this.voiceManager = voiceManager;
		this.clientThread = clientThread;
		setBorder(new EmptyBorder(0, 6, 6, 6));

		JButton importButton = new JButton("Import");
		importButton.setToolTipText("Add player and NPC voices from a file or pasted text");
		importButton.addActionListener(event -> new VoiceImportDialog(this, voiceManager, clientThread).setVisible(true));

		JPopupMenu exportMenu = new JPopupMenu();
		JMenuItem copyItem = new JMenuItem("Copy to clipboard");
		copyItem.addActionListener(event -> withExport(this::copyToClipboard));
		exportMenu.add(copyItem);
		JMenuItem saveItem = new JMenuItem("Save to file...");
		saveItem.addActionListener(event -> withExport(this::saveToFile));
		exportMenu.add(saveItem);

		JButton exportButton = new JButton("Export");
		exportButton.setToolTipText("Copy or save your player and NPC voices, to share them or use them in another profile");
		exportButton.addActionListener(event -> exportMenu.show(exportButton, 0, exportButton.getHeight()));

		add(importButton);
		add(exportButton);
	}

	private void withExport(BiConsumer<String, Integer> exporter) {
		// the voice lists belong to the client thread
		clientThread.invokeLater(() -> {
			VoiceConfigDatum voices = VoiceListText.exportDatum(voiceManager.listPlayerVoices(),
				voiceManager.listNpcNameVoices(), voiceManager.listNpcIdVoices());

			SwingUtilities.invokeLater(() -> {
				int count = VoiceListText.count(voices);
				if (count == 0) {
					JOptionPane.showMessageDialog(this, "You have no player or NPC voices to export yet.",
						EXPORT_TITLE, JOptionPane.INFORMATION_MESSAGE);
					return;
				}
				exporter.accept(VoiceListText.toJson(voices), count);
			});
		});
	}

	private void copyToClipboard(String json, int count) {
		try {
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
		} catch (IllegalStateException e) {
			log.warn("Failed to copy voices to the clipboard", e);
			JOptionPane.showMessageDialog(this, "The clipboard is busy, try again.", EXPORT_TITLE,
				JOptionPane.ERROR_MESSAGE);
			return;
		}
		JOptionPane.showMessageDialog(this, "Copied " + VoiceImportDialog.voices(count) + " to the clipboard.",
			EXPORT_TITLE, JOptionPane.INFORMATION_MESSAGE);
	}

	private void saveToFile(String json, int count) {
		JFileChooser chooser = new JFileChooser(System.getProperty("user.home"));
		chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), EXPORT_FILE_NAME));
		if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

		Path path = chooser.getSelectedFile().toPath();
		if (Files.exists(path)) {
			int answer = JOptionPane.showConfirmDialog(this, path.getFileName() + " already exists. Replace it?",
				EXPORT_TITLE, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
			if (answer != JOptionPane.YES_OPTION) return;
		}

		try {
			Files.writeString(path, json, StandardCharsets.UTF_8);
		} catch (IOException e) {
			log.warn("Failed to save voices to {}", path, e);
			JOptionPane.showMessageDialog(this, "Could not save " + path.getFileName() + ".", EXPORT_TITLE,
				JOptionPane.ERROR_MESSAGE);
			return;
		}
		JOptionPane.showMessageDialog(this, "Saved " + VoiceImportDialog.voices(count) + " to " + path + ".",
			EXPORT_TITLE, JOptionPane.INFORMATION_MESSAGE);
	}
}
