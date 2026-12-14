package dev.phyce.naturalspeech.ui.panels;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.tts.MuteManager;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.DynamicGridLayout;

/**
 * Shows the active mute mode and switches it.
 * Mute mode speaks everyone except the muted players and NPCs (the default).
 * Listen-only mode speaks only the listened players and NPCs.
 * The right-click Voice menu offers Mute or Listen to match the mode.
 * Both lists are kept when switching.
 */
public class MuteModePanel extends JPanel {

	private final MuteManager muteManager;
	private final JLabel modeLabel = new JLabel();
	private final JButton modeButton = new JButton();

	@Inject
	public MuteModePanel(MuteManager muteManager, ClientThread clientThread) {
		this.muteManager = muteManager;

		this.setLayout(new DynamicGridLayout(0, 1, 0, 5));
		this.setOpaque(false);

		modeButton.setFocusable(false);
		modeButton.setToolTipText("Your mute list and your listen list are both kept when you switch.");
		// MuteManager's lists are changed on the client thread by the right-click menu, so switch and save there.
		modeButton.addActionListener(e -> clientThread.invokeLater(() -> {
			muteManager.setListenMode(!muteManager.isListenMode());
			muteManager.saveConfig();
			SwingUtilities.invokeLater(this::refresh);
		}));

		this.add(modeLabel);
		this.add(modeButton);
		refresh();
	}

	private void refresh() {
		if (muteManager.isListenMode()) {
			modeLabel.setText("<html><body style='width:150px'><b>Listen-only mode</b><br>"
				+ "Only the players and NPCs you listen to are spoken. "
				+ "Everyone else is silent, including system messages and your own chat.<br>"
				+ "Right-click someone, open Voice and pick Listen.</body></html>");
			modeButton.setText("Switch to Mute mode");
		}
		else {
			modeLabel.setText("<html><body style='width:150px'><b>Mute mode</b><br>"
				+ "Everyone is spoken except the players and NPCs you mute.<br>"
				+ "Right-click someone, open Voice and pick Mute.</body></html>");
			modeButton.setText("Switch to Listen-only mode");
		}
	}
}
