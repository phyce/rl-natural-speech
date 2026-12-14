package dev.phyce.naturalspeech.ui.panels;

import dev.phyce.naturalspeech.tts.CustomModelRepository;
import dev.phyce.naturalspeech.tts.ModelRepository;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import java.awt.Color;
import java.awt.GridLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.LinkBrowser;

/**
 * The user's own Piper voice packs, listed under the built-in ones, with the folder they go in and why any were skipped.
 */
@Slf4j
public class CustomModelsPanel extends JPanel {

	private static final String HINT = "Use your own Piper voices: put a voice's .onnx file and its .onnx.json"
		+ " config in this folder, then press Rescan.";

	private final TextToSpeech textToSpeech;
	private final ModelRepository modelRepository;
	private final CustomModelRepository customModelRepository;
	@Getter
	private final ModelRepository.ModelRepositoryListener repositoryListener;

	public CustomModelsPanel(TextToSpeech textToSpeech, ModelRepository modelRepository) {
		this.textToSpeech = textToSpeech;
		this.modelRepository = modelRepository;
		this.customModelRepository = modelRepository.getCustomModelRepository();
		this.repositoryListener = new ModelRepository.ModelRepositoryListener() {
			@Override
			public void onRepositoryChanged(String modelName) {
				SwingUtilities.invokeLater(CustomModelsPanel.this::rebuild);
			}

			@Override
			public void onRefresh() {
				SwingUtilities.invokeLater(CustomModelsPanel.this::rebuild);
			}
		};

		this.setLayout(new DynamicGridLayout(0, 1, 0, 5));
		this.setOpaque(false);

		rebuild();
	}

	public void rebuild() {
		this.removeAll();

		JLabel title = new JLabel("Custom Voice Packs");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setBorder(new EmptyBorder(5, 0, 0, 0));
		this.add(title);
		this.add(wrappedLabel(HINT, ColorScheme.LIGHT_GRAY_COLOR));

		for (CustomModelRepository.CustomModel model : customModelRepository.getModels()) {
			this.add(new CustomModelListItem(textToSpeech, modelRepository, model));
		}

		for (String problem : customModelRepository.getProblems()) {
			this.add(wrappedLabel(problem, ColorScheme.PROGRESS_ERROR_COLOR));
		}

		JTextField folderField = new JTextField(customModelRepository.getFolder().toString());
		folderField.setToolTipText("Custom voice packs folder");
		folderField.setEditable(false);
		this.add(folderField);

		JButton openButton = new JButton("Open folder");
		openButton.addActionListener(e -> openFolder());

		JButton rescanButton = new JButton("Rescan");
		rescanButton.setToolTipText("Look for added, changed or removed voice packs in the folder");
		rescanButton.addActionListener(e -> modelRepository.refresh());

		JPanel buttonPanel = new JPanel(new GridLayout(1, 2, 5, 0));
		buttonPanel.setOpaque(false);
		buttonPanel.add(openButton);
		buttonPanel.add(rescanButton);
		this.add(buttonPanel);

		this.revalidate();
		this.repaint();
	}

	private void openFolder() {
		Path folder = customModelRepository.getFolder();
		try {
			Files.createDirectories(folder);
		} catch (IOException e) {
			log.error("Could not create the custom voice packs folder {}", folder, e);
			JOptionPane.showMessageDialog(this, "Could not create " + folder + ":\n" + e.getMessage(),
				"Custom voice packs", JOptionPane.ERROR_MESSAGE);
			return;
		}
		LinkBrowser.open(folder.toString());
	}

	private static JLabel wrappedLabel(String text, Color color) {
		JLabel label = new JLabel("<html><body style='width:150px'>" + escapeHtml(text) + "</body></html>");
		label.setForeground(color);
		return label;
	}

	static String escapeHtml(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
