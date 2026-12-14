package dev.phyce.naturalspeech.ui.panels;

import dev.phyce.naturalspeech.configs.VoiceListText;
import dev.phyce.naturalspeech.tts.VoiceManager;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;

/**
 * Paste or load player and NPC voices, see what will be imported and what can't be read, then merge or replace.
 */
@Slf4j
class VoiceImportDialog extends JDialog {

	private static final String TITLE = "Import voices";
	private static final long MAX_FILE_BYTES = 1024 * 1024;
	private static final int MAX_PROBLEMS_SHOWN = 50;
	private static final int PREVIEW_DELAY_MS = 250;

	private final Component parent;
	private final VoiceManager voiceManager;
	private final ClientThread clientThread;

	private final JTextArea input = new JTextArea(12, 36);
	private final JLabel status = new JLabel();
	private final JTextArea problems = new JTextArea(5, 36);
	private final JScrollPane problemsScroll = new JScrollPane(problems);
	private final JRadioButton merge = new JRadioButton("Merge: keep my voices, imported names replace matching ones", true);
	private final JRadioButton replace = new JRadioButton("Replace: remove my player and NPC voices first");
	private final JButton importButton = new JButton("Import");

	VoiceImportDialog(Component parent, VoiceManager voiceManager, ClientThread clientThread) {
		super(SwingUtilities.getWindowAncestor(parent), TITLE, ModalityType.APPLICATION_MODAL);
		this.parent = parent;
		this.voiceManager = voiceManager;
		this.clientThread = clientThread;
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);

		JLabel hint = new JLabel("<html>Paste an export here, or load it from a file.<br>"
			+ "You can also type one voice per line:<br>"
			+ "&nbsp;&nbsp;Hans=libritts:12 &nbsp;(NPC name)<br>"
			+ "&nbsp;&nbsp;player:Zezima=libritts:40<br>"
			+ "&nbsp;&nbsp;npcid:3077=libritts:5<br>"
			+ "Voices after a comma are fallbacks: Hans=libritts:12, vctk:3<br>"
			+ "Lines starting with # are ignored.</html>");

		input.setLineWrap(false);
		Timer previewTimer = new Timer(PREVIEW_DELAY_MS, event -> preview());
		previewTimer.setRepeats(false);
		input.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent event) {
				previewTimer.restart();
			}

			@Override
			public void removeUpdate(DocumentEvent event) {
				previewTimer.restart();
			}

			@Override
			public void changedUpdate(DocumentEvent event) {
				previewTimer.restart();
			}
		});

		problems.setEditable(false);
		problems.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
		problemsScroll.setVisible(false);

		JPanel preview = new JPanel(new BorderLayout(0, 4));
		preview.add(status, BorderLayout.NORTH);
		preview.add(problemsScroll, BorderLayout.CENTER);

		JPanel center = new JPanel(new BorderLayout(0, 6));
		center.add(new JScrollPane(input), BorderLayout.CENTER);
		center.add(preview, BorderLayout.SOUTH);

		ButtonGroup mode = new ButtonGroup();
		mode.add(merge);
		mode.add(replace);

		JButton loadButton = new JButton("Load file...");
		loadButton.addActionListener(event -> loadFile());
		JButton cancelButton = new JButton("Cancel");
		cancelButton.addActionListener(event -> dispose());
		importButton.addActionListener(event -> runImport());

		JPanel buttons = new JPanel(new BorderLayout());
		buttons.add(loadButton, BorderLayout.WEST);
		JPanel confirmButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
		confirmButtons.add(cancelButton);
		confirmButtons.add(importButton);
		buttons.add(confirmButtons, BorderLayout.EAST);

		JPanel bottom = new JPanel(new GridLayout(0, 1, 0, 4));
		bottom.add(merge);
		bottom.add(replace);
		bottom.add(buttons);

		JPanel content = new JPanel(new BorderLayout(0, 8));
		content.setBorder(new EmptyBorder(10, 10, 10, 10));
		content.add(hint, BorderLayout.NORTH);
		content.add(center, BorderLayout.CENTER);
		content.add(bottom, BorderLayout.SOUTH);
		setContentPane(content);

		preview();
		pack();
		setLocationRelativeTo(parent);
	}

	private void preview() {
		showResult(VoiceListText.parse(input.getText()));
	}

	private void showResult(VoiceListText.ParseResult result) {
		int count = result.count();
		List<String> resultProblems = result.getProblems();

		if (input.getText().isBlank()) {
			status.setText("Nothing to import yet.");
		}
		else if (count == 0 && resultProblems.isEmpty()) {
			status.setText("No voices found.");
		}
		else if (resultProblems.isEmpty()) {
			status.setText(voices(count) + " ready to import.");
		}
		else if (count == 0) {
			status.setText("Nothing can be imported. Problems:");
		}
		else {
			status.setText(voices(count) + " ready. These will be skipped:");
		}

		StringBuilder text = new StringBuilder();
		resultProblems.stream().limit(MAX_PROBLEMS_SHOWN).forEach(problem -> text.append(problem).append('\n'));
		if (resultProblems.size() > MAX_PROBLEMS_SHOWN) {
			text.append("... and ").append(resultProblems.size() - MAX_PROBLEMS_SHOWN).append(" more\n");
		}
		problems.setText(text.toString().stripTrailing());
		problems.setCaretPosition(0);

		boolean showProblems = !resultProblems.isEmpty();
		if (problemsScroll.isVisible() != showProblems) {
			problemsScroll.setVisible(showProblems);
			pack();
		}
		importButton.setEnabled(count > 0);
	}

	private void loadFile() {
		JFileChooser chooser = new JFileChooser(System.getProperty("user.home"));
		chooser.setFileFilter(new FileNameExtensionFilter("Voice exports (*.json, *.txt)", "json", "txt"));
		if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

		Path path = chooser.getSelectedFile().toPath();
		try {
			if (Files.size(path) > MAX_FILE_BYTES) {
				error(path.getFileName() + " is too big to be a voice export.");
				return;
			}
			input.setText(Files.readString(path, StandardCharsets.UTF_8));
			input.setCaretPosition(0);
			preview();
		} catch (IOException e) {
			log.warn("Failed to read voice import file {}", path, e);
			error("Could not read " + path.getFileName() + ". Is it a text file?");
		}
	}

	private void runImport() {
		VoiceListText.ParseResult result = VoiceListText.parse(input.getText());
		showResult(result);
		int count = result.count();
		if (count == 0) return;

		boolean replacing = replace.isSelected();
		if (replacing) {
			int answer = JOptionPane.showConfirmDialog(this,
				"<html>Remove all player and NPC voices from Set Voices, then add the " + voices(count)
					+ " from the import?<br>Export first if you might want them back.</html>",
				TITLE, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
			if (answer != JOptionPane.YES_OPTION) return;
		}

		int skipped = result.getProblems().size();
		clientThread.invokeLater(() -> {
			voiceManager.importVoices(result.getVoices(), replacing);
			SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(parent,
				"Imported " + voices(count) + "." + (skipped > 0 ? " Skipped " + skipped + " with problems." : ""),
				TITLE, JOptionPane.INFORMATION_MESSAGE));
		});
		dispose();
	}

	private void error(String message) {
		JOptionPane.showMessageDialog(this, message, TITLE, JOptionPane.ERROR_MESSAGE);
	}

	static String voices(int count) {
		return count + (count == 1 ? " voice" : " voices");
	}
}
