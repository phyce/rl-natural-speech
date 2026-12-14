package dev.phyce.naturalspeech.ui.panels;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.tts.MuteManager;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.HierarchyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPCComposition;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.util.Text;

/**
 * The Muted sub-tab of Set Voices: shows whether listen mode is on, who is listened to and who is muted,
 * and undoes any of them.
 */
public class MuteListPanel extends JPanel {

	private static final String PLAYER = "player";
	private static final String NPC = "NPC";

	private final MuteManager muteManager;
	private final ClientThread clientThread;
	private final Client client;
	private final JPanel content = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
	private final Runnable muteListener = () -> SwingUtilities.invokeLater(this::refreshIfShowing);

	@Inject
	public MuteListPanel(MuteManager muteManager, ClientThread clientThread, Client client) {
		super(new BorderLayout());
		this.muteManager = muteManager;
		this.clientThread = clientThread;
		this.client = client;

		content.setBorder(new EmptyBorder(6, 6, 6, 6));
		JPanel top = new JPanel(new BorderLayout());
		top.add(content, BorderLayout.NORTH);
		JScrollPane scroll = new JScrollPane(top);
		scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
		scroll.setBorder(null);
		add(scroll, BorderLayout.CENTER);

		// refresh whenever the tab is shown, NPC names can only be looked up once the game has loaded
		addHierarchyListener(event -> {
			if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) refresh();
		});
		muteManager.addChangeListener(muteListener);
	}

	public void shutdown() {
		muteManager.removeChangeListener(muteListener);
	}

	private void refreshIfShowing() {
		if (isShowing()) refresh();
	}

	private void refresh() {
		// MuteManager's lists are changed on the client thread by the right-click menu, read them there
		clientThread.invokeLater(() -> {
			boolean listenMode = muteManager.isListenMode();
			List<Row> listened = new ArrayList<>();
			listened.addAll(playerRows(muteManager.getListenedUsernames(), muteManager::unlistenUsername));
			listened.addAll(npcRows(muteManager.getListenedNpcIds(), muteManager::unlistenNpcId));
			List<Row> muted = new ArrayList<>();
			muted.addAll(playerRows(muteManager.getMutedUsernames(), muteManager::unmuteUsername));
			muted.addAll(npcRows(muteManager.getMutedNpcIds(), muteManager::unmuteNpcId));

			SwingUtilities.invokeLater(() -> render(listenMode, listened, muted));
		});
	}

	private static List<Row> playerRows(List<String> usernames, Consumer<String> undo) {
		return usernames.stream()
			.sorted()
			.map(username -> new Row(username, PLAYER, null, () -> undo.accept(username)))
			.collect(Collectors.toList());
	}

	/**
	 * Right-click Mute and Listen store an NPC's id and its composition id, which differ for NPCs that transform.
	 * Ids that share a name become one row, and an unnamed base id joins the row of an id it transforms into,
	 * so the row's X undoes the NPC completely.
	 */
	private List<Row> npcRows(List<Integer> npcIds, Consumer<Integer> undo) {
		int state = client.getGameState().getState();
		boolean canLookUp = state >= GameState.LOGIN_SCREEN.getState();
		boolean loggedIn = state == GameState.LOGGED_IN.getState();

		Map<Integer, NPCComposition> compositions = new HashMap<>();
		Map<String, List<Integer>> idsByKey = new LinkedHashMap<>();
		Map<String, String> labels = new HashMap<>();
		Map<Integer, String> keyOfId = new HashMap<>();
		List<Integer> unnamed = new ArrayList<>();

		for (Integer npcId : npcIds) {
			NPCComposition composition = canLookUp ? client.getNpcDefinition(npcId) : null;
			compositions.put(npcId, composition);
			String name = npcName(composition);
			if (name == null) {
				unnamed.add(npcId);
				continue;
			}
			addNpc(idsByKey, labels, keyOfId, name.toLowerCase(), name, npcId);
		}

		for (Integer npcId : unnamed) {
			NPCComposition composition = compositions.get(npcId);
			int[] variants = composition == null ? null : composition.getConfigs();
			String key = null;
			String label = null;
			if (variants != null) {
				for (int variantId : variants) {
					if (variantId != -1 && keyOfId.containsKey(variantId)) {
						key = keyOfId.get(variantId);
						break;
					}
				}
				// transform() reads the player's varbits, which only exist while logged in
				if (key == null && loggedIn) {
					String name = npcName(composition.transform());
					if (name != null) {
						key = name.toLowerCase();
						label = name;
					}
				}
			}
			if (key == null) {
				key = "#" + npcId;
				label = "NPC #" + npcId;
			}
			addNpc(idsByKey, labels, keyOfId, key, label, npcId);
		}

		List<Row> rows = new ArrayList<>();
		idsByKey.forEach((key, ids) -> {
			String idText = ids.stream().map(String::valueOf).collect(Collectors.joining(", "));
			rows.add(new Row(labels.get(key), NPC, "NPC id " + idText, () -> ids.forEach(undo)));
		});
		rows.sort((a, b) -> a.getLabel().compareToIgnoreCase(b.getLabel()));
		return rows;
	}

	private static void addNpc(Map<String, List<Integer>> idsByKey, Map<String, String> labels,
							   Map<Integer, String> keyOfId, String key, @CheckForNull String label, int npcId) {
		idsByKey.computeIfAbsent(key, k -> new ArrayList<>()).add(npcId);
		if (label != null) labels.putIfAbsent(key, label);
		keyOfId.put(npcId, key);
	}

	@CheckForNull
	private static String npcName(@CheckForNull NPCComposition composition) {
		String name = composition == null || composition.getName() == null ? null : Text.removeTags(composition.getName());
		return name == null || name.isBlank() || name.equalsIgnoreCase("null") ? null : name;
	}

	private void render(boolean listenMode, List<Row> listened, List<Row> muted) {
		content.removeAll();

		if (listenMode) {
			content.add(hint("<b>Listen mode is on.</b> Only the players and NPCs under Listening to are spoken. "
				+ (listened.isEmpty() ? "Nobody is listed, so nobody is spoken." : "Everyone else is silent.")));
			JButton stopButton = new JButton("Stop listen mode");
			stopButton.setToolTipText("Speak everyone again. Like right-click Stop Listen Mode, this clears the listen list.");
			stopButton.addActionListener(event -> clientThread.invokeLater(() -> {
				muteManager.setListenMode(false);
				muteManager.clearListens();
			}));
			content.add(stopButton);
		}

		if (listenMode || !listened.isEmpty()) {
			content.add(header("Listening to"));
			if (!listenMode) content.add(hint("Only used while listen mode is on."));
			if (listened.isEmpty()) {
				content.add(hint("Nobody yet. Right-click a player or NPC, open Voice and pick Listen."));
			}
			listened.forEach(row -> content.add(buildRow(row, "Stop listening to ")));
		}

		content.add(header("Muted"));
		if (listenMode && !muted.isEmpty()) content.add(hint("Not used while listen mode is on."));
		if (muted.isEmpty()) {
			content.add(hint("Nobody is muted. Right-click a player or NPC, open Voice and pick Mute."));
		}
		muted.forEach(row -> content.add(buildRow(row, "Unmute ")));

		content.add(header("Custom voices"));
		content.add(hint("Players and NPCs with a voice you picked are in the Players and NPCs tabs."));

		content.revalidate();
		content.repaint();
	}

	private JPanel buildRow(Row row, String undoTooltip) {
		JPanel panel = new JPanel(new BorderLayout(4, 0));
		panel.setBorder(new EmptyBorder(4, 6, 4, 4));
		panel.setBackground(ColorScheme.DARKER_GRAY_COLOR);

		JLabel name = new JLabel(row.getLabel());
		name.setToolTipText(row.getTooltip());
		panel.add(name, BorderLayout.CENTER);

		JLabel kind = new JLabel(row.getKind());
		kind.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
		JButton undoButton = new JButton("X");
		undoButton.setToolTipText(undoTooltip + row.getLabel());
		undoButton.setMargin(new Insets(0, 4, 0, 4));
		undoButton.addActionListener(event -> clientThread.invokeLater(row.getUndo()));

		JPanel east = new JPanel(new BorderLayout(6, 0));
		east.setOpaque(false);
		east.add(kind, BorderLayout.CENTER);
		east.add(undoButton, BorderLayout.EAST);
		panel.add(east, BorderLayout.EAST);
		return panel;
	}

	private static JLabel header(String text) {
		JLabel label = new JLabel(text);
		label.setForeground(ColorScheme.BRAND_ORANGE);
		label.setBorder(new EmptyBorder(6, 0, 0, 0));
		return label;
	}

	private static JLabel hint(String html) {
		JLabel label = new JLabel("<html><body style='width:150px'>" + html + "</body></html>");
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		label.setFont(label.getFont().deriveFont(Font.PLAIN, 10f));
		return label;
	}

	@Value
	private static class Row {
		String label;
		String kind;
		@CheckForNull
		String tooltip;
		Runnable undo;
	}
}
