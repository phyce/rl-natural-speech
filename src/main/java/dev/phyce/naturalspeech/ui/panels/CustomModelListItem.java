package dev.phyce.naturalspeech.ui.panels;

import dev.phyce.naturalspeech.tts.CustomModelRepository;
import dev.phyce.naturalspeech.tts.ModelRepository;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import java.awt.Dimension;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import javax.swing.GroupLayout;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.LayoutStyle;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.util.SwingUtil;

/**
 * A custom voice pack in the voice pack list: the same look and toggle as {@link ModelListItem}, without the download,
 * and Remove asks first because it deletes the user's own files.
 */
@Slf4j
public class CustomModelListItem extends JPanel {

	private static final int BOTTOM_LINE_HEIGHT = 16;
	private static final int DELETE_ATTEMPTS = 4;

	private final TextToSpeech textToSpeech;
	private final ModelRepository modelRepository;
	private final CustomModelRepository.CustomModel model;
	private final String modelName;

	public CustomModelListItem(TextToSpeech textToSpeech, ModelRepository modelRepository,
							   CustomModelRepository.CustomModel model) {
		this.textToSpeech = textToSpeech;
		this.modelRepository = modelRepository;
		this.model = model;
		this.modelName = model.getModelName();

		this.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		this.setOpaque(true);
		this.setBorder(new EmptyBorder(5, 5, 5, 5));

		GroupLayout layout = new GroupLayout(this);
		this.setLayout(layout);

		JLabel name = new JLabel(modelName);
		name.setFont(FontManager.getRunescapeBoldFont());

		JLabel description = new JLabel(String.format("<html><p>%s</p></html>", model.getDescription()));
		description.setVerticalAlignment(JLabel.TOP);

		JLabel memorySize = new JLabel(model.getMemorySize());
		memorySize.setFont(FontManager.getRunescapeSmallFont());

		JToggleButton toggleButton = new JToggleButton();
		SwingUtil.removeButtonDecorations(toggleButton);
		toggleButton.setIcon(ModelListItem.OFF_SWITCHER);
		toggleButton.setSelectedIcon(ModelListItem.ON_SWITCHER);
		toggleButton.setPreferredSize(new Dimension(25, 0));
		toggleButton.setSelected(textToSpeech.getModelConfig().isModelEnabled(modelName));
		toggleButton.addActionListener(l -> setModelEnabled(toggleButton.isSelected()));

		layout.setHorizontalGroup(layout
			.createParallelGroup()
			.addComponent(name, 0, GroupLayout.PREFERRED_SIZE, 0x7000)
			.addComponent(description, 0, GroupLayout.PREFERRED_SIZE, 0x7000)
			.addGroup(layout.createSequentialGroup()
				.addComponent(memorySize)
				.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED, GroupLayout.PREFERRED_SIZE, 0x7000)
				.addComponent(toggleButton, 25, 25, 25)
			)
		);

		int lineHeight = description.getFontMetrics(description.getFont()).getHeight();
		layout.setVerticalGroup(layout
			.createSequentialGroup()
			.addGap(2)
			.addComponent(name)
			.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED, GroupLayout.PREFERRED_SIZE, 100)
			.addComponent(description, lineHeight, GroupLayout.PREFERRED_SIZE, lineHeight * 4)
			.addPreferredGap(LayoutStyle.ComponentPlacement.RELATED, GroupLayout.PREFERRED_SIZE, 100)
			.addGroup(layout.createParallelGroup(GroupLayout.Alignment.BASELINE)
				.addComponent(memorySize, BOTTOM_LINE_HEIGHT, BOTTOM_LINE_HEIGHT, BOTTOM_LINE_HEIGHT)
				.addComponent(toggleButton, BOTTOM_LINE_HEIGHT, BOTTOM_LINE_HEIGHT, BOTTOM_LINE_HEIGHT)
			)
			.addGap(2)
		);

		this.setToolTipText("Right click for other settings.");
		JMenuItem setProcessCount = new JMenuItem("Set Process Count");
		setProcessCount.addActionListener(ev -> setProcessCount());
		JMenuItem remove = new JMenuItem("Remove");
		remove.addActionListener(ev -> remove());
		ModelListItem.addPopupMenu(this, setProcessCount, remove);
	}

	private void setModelEnabled(boolean enabled) {
		log.debug("Toggling custom voice pack {} into {}", modelName, enabled);
		textToSpeech.getModelConfig().setModelEnabled(modelName, enabled);
		if (!textToSpeech.isPiperStarted()) return;

		if (enabled) {
			try {
				textToSpeech.startPiperForModel(model.getModelLocal());
			} catch (IOException e) {
				log.error("Failed to start custom voice pack {}", modelName, e);
				showError("Could not start " + modelName + ":\n" + e.getMessage());
			}
		}
		else {
			stopPiper();
		}
	}

	private void stopPiper() {
		try {
			textToSpeech.stopPiperForModel(model.getModelLocal());
		} catch (RuntimeException e) {
			// stopPiperForModel throws when nothing is running for the model
			log.debug("No piper running for {}", modelName);
		}
	}

	private void setProcessCount() {
		JFrame alwaysOnTopFrame = new JFrame();
		alwaysOnTopFrame.setAlwaysOnTop(true);
		Integer result = (Integer) JOptionPane.showInputDialog(alwaysOnTopFrame,
			"<html><p>Text-to-speech will run faster with more processes.</p>" +
				"<p><strong>At the cost of memory</strong>, every process uses ~100MB of memory.</p></html>",
			"Set Number of Processes For This Model",
			JOptionPane.WARNING_MESSAGE,
			null,
			new Integer[] {1, 2, 3},
			textToSpeech.getModelConfig().getModelProcessCount(modelName));
		alwaysOnTopFrame.dispose();

		if (result != null) {
			textToSpeech.getModelConfig().setModelProcessCount(modelName, result);
			// same as the built-in packs: restart every process with the new configuration
			if (textToSpeech.isPiperStarted()) textToSpeech.startPiper();
		}
	}

	private void remove() {
		String folder = model.getFiles().get(0).getParent().toString();
		int result = JOptionPane.showConfirmDialog(this,
			"<html><body style='width:250px'>Remove <b>" + modelName + "</b>?<br><br>"
				+ "This deletes its files from " + CustomModelsPanel.escapeHtml(folder) + "</body></html>",
			"Remove custom voice pack",
			JOptionPane.YES_NO_OPTION,
			JOptionPane.WARNING_MESSAGE);
		if (result != JOptionPane.YES_OPTION) return;

		if (textToSpeech.isPiperStarted()) stopPiper();
		textToSpeech.getModelConfig().resetPiperConfig(modelName);

		modelRepository.getExecutor().execute(() -> deleteFiles(1));
	}

	private void deleteFiles(int attempt) {
		try {
			modelRepository.getCustomModelRepository().delete(modelName);
		} catch (IOException e) {
			if (attempt < DELETE_ATTEMPTS) {
				// a piper that was just stopped can hold the .onnx open for a moment (Windows refuses the delete)
				modelRepository.getExecutor().schedule(() -> deleteFiles(attempt + 1), 500, TimeUnit.MILLISECONDS);
				return;
			}
			log.error("Failed to delete custom voice pack {}", modelName, e);
			SwingUtilities.invokeLater(() -> showError("Could not delete the files of " + modelName + ":\n"
				+ e.getMessage()));
		}
		// rescans the folder and updates every panel
		modelRepository.refresh();
	}

	private void showError(String message) {
		JOptionPane.showMessageDialog(this, message, "Custom voice pack", JOptionPane.ERROR_MESSAGE);
	}
}
