package dev.phyce.naturalspeech;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.enums.WhileInDialog;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import java.util.HashSet;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.widgets.ComponentID;
import net.runelite.api.widgets.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.util.Text;

/**
 * Tracks NPC and player dialogs for the "While in dialog" setting (lower or mute other speech)
 * and for skipping the overhead text of the NPC being talked to.
 * <p>
 * A conversation starts when an NPC or player dialog opens and lasts while an NPC, player or
 * option dialog is open. Client thread only, fed by SpeechEventHandler's widget events.
 */
@Slf4j
@Singleton
public class DialogFocus {

	// How much "Quieter" lowers other speech
	private static final float QUIETER_DB = -12f;
	// Queues "Mute other speech" leaves alone
	private static final Set<String> FOCUSED_QUEUES = Set.of(MagicUsernames.DIALOG, MagicUsernames.VOICE_EXPLORER);

	private final Client client;
	private final ClientThread clientThread;
	private final NaturalSpeechConfig config;
	private final TextToSpeech textToSpeech;

	private boolean conversationOpen = false;
	private int dialogLoadedTick = -1;
	// NPCs speaking in the current conversation (standardized names); multi-NPC conversations add more
	private final Set<String> npcNames = new HashSet<>();

	@Inject
	public DialogFocus(Client client, ClientThread clientThread, NaturalSpeechConfig config,
					   TextToSpeech textToSpeech) {
		this.client = client;
		this.clientThread = clientThread;
		this.config = config;
		this.textToSpeech = textToSpeech;
	}

	public void onWidgetLoaded(int groupId) {
		if (groupId != InterfaceID.DIALOG_NPC && groupId != InterfaceID.DIALOG_PLAYER) return;

		dialogLoadedTick = client.getTickCount();
		if (!conversationOpen) {
			conversationOpen = true;
			npcNames.clear();
			if (config.whileInDialog() == WhileInDialog.MUTE_OTHER_SPEECH) {
				log.trace("Dialog opened, silencing other speech");
				textToSpeech.silenceQueuesExcept(FOCUSED_QUEUES);
			}
		}

		if (groupId == InterfaceID.DIALOG_NPC) {
			// The name widget is filled in at tick end, but the NPC we clicked Talk-to on is known now,
			// so an overhead line in this same tick is caught too.
			Player localPlayer = client.getLocalPlayer();
			Actor interacting = localPlayer != null ? localPlayer.getInteracting() : null;
			if (interacting instanceof NPC) {
				addNpcName(interacting.getName());
			}
			// The speaker isn't always the NPC we clicked (multi-NPC conversations)
			clientThread.invokeAtTickEnd(() -> {
				Widget nameWidget = client.getWidget(ComponentID.DIALOG_NPC_NAME);
				if (nameWidget != null) addNpcName(nameWidget.getText());
			});
		}
	}

	public void onWidgetClosed(int groupId) {
		if (groupId != InterfaceID.DIALOG_NPC && groupId != InterfaceID.DIALOG_PLAYER
			&& groupId != InterfaceID.DIALOG_OPTION) return;
		// Going to the next line closes one dialog and opens the next in the same tick,
		// so wait until tick end to see whether the conversation is really over.
		clientThread.invokeAtTickEnd(() -> {
			if (!isDialogShown()) endConversation();
		});
	}

	public boolean isMutingOtherSpeech() {
		return config.whileInDialog() == WhileInDialog.MUTE_OTHER_SPEECH && isDialogActive();
	}

	/**
	 * Volume change in dB for speech other than the dialog itself: negative while "Quieter" applies, else 0.
	 */
	public float otherSpeechVolumeOffsetDb() {
		return config.whileInDialog() == WhileInDialog.QUIETER && isDialogActive() ? QUIETER_DB : 0;
	}

	public boolean isInDialogWith(NPC npc) {
		if (npcNames.isEmpty() || !isConversationOpen()) return false;
		String name = standardize(npc.getName());
		return name != null && npcNames.contains(name);
	}

	// A dialog is open, or its lines are still being read out
	private boolean isDialogActive() {
		return isConversationOpen() || textToSpeech.isQueuePlaying(MagicUsernames.DIALOG);
	}

	private boolean isConversationOpen() {
		if (!conversationOpen) return false;
		// In case the close was missed (e.g. logged out mid-dialog). Not checked in the tick a dialog
		// loads, so a dialog that is still being set up isn't mistaken for a closed one.
		if (client.getTickCount() != dialogLoadedTick && !isDialogShown()) {
			endConversation();
			return false;
		}
		return true;
	}

	private void endConversation() {
		conversationOpen = false;
		npcNames.clear();
	}

	private boolean isDialogShown() {
		return isShown(ComponentID.DIALOG_NPC_TEXT)
			|| isShown(ComponentID.DIALOG_PLAYER_TEXT)
			|| isShown(ComponentID.DIALOG_OPTION_OPTIONS);
	}

	private boolean isShown(int componentId) {
		Widget widget = client.getWidget(componentId);
		return widget != null && !widget.isHidden();
	}

	private void addNpcName(String name) {
		if (!conversationOpen) return;
		String standardized = standardize(name);
		if (standardized != null && !standardized.isEmpty()) npcNames.add(standardized);
	}

	private static String standardize(String name) {
		return name == null ? null : Text.standardize(name);
	}
}
