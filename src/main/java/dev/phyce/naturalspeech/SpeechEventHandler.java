package dev.phyce.naturalspeech;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.enums.BossRegions;
import static dev.phyce.naturalspeech.enums.Locations.inGrandExchange;
import static dev.phyce.naturalspeech.enums.Locations.inMasteringMixology;
import dev.phyce.naturalspeech.enums.SpeechType;
import dev.phyce.naturalspeech.exceptions.ModelLocalUnavailableException;
import dev.phyce.naturalspeech.exceptions.VoiceSelectionOutOfOption;
import dev.phyce.naturalspeech.helpers.PluginHelper;
import static dev.phyce.naturalspeech.helpers.PluginHelper.*;
import dev.phyce.naturalspeech.spamdetection.MessageDuplicateSuppressor;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.MuteManager;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import dev.phyce.naturalspeech.tts.VoiceSource;
import dev.phyce.naturalspeech.utils.TextUtil;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.CheckForNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ParamID;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.OverheadTextChanged;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.NpcID;
import net.runelite.api.widgets.ComponentID;
import net.runelite.api.widgets.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

@Slf4j
public class SpeechEventHandler {

	private final Client client;
	private final NaturalSpeechConfig config;
	private final TextToSpeech textToSpeech;
	private final VoiceManager voiceManager;
	private final MuteManager muteManager;
	private final SpamDetection spamDetection;
	private final MessageDuplicateSuppressor duplicateSuppressor;

	private final ClientThread clientThread;

	@Inject
	public SpeechEventHandler(Client client, TextToSpeech textToSpeech, NaturalSpeechConfig config,
							  VoiceManager voiceManager, MuteManager muteManager, SpamDetection spamDetection,
							  MessageDuplicateSuppressor duplicateSuppressor, ClientThread clientThread) {
		this.client = client;
		this.textToSpeech = textToSpeech;
		this.config = config;
		this.voiceManager = voiceManager;
		this.muteManager = muteManager;
		this.spamDetection = spamDetection;
		this.duplicateSuppressor = duplicateSuppressor;

		this.clientThread = clientThread;
	}

	@Subscribe(priority=-100)
	private void onChatMessage(ChatMessage message) throws ModelLocalUnavailableException {
		if (!textToSpeech.isAnyEngineRunning()) return;
		log.debug("Message received: " + message.toString());

		String username;
		int distance;
		int volumeBoost = 0;
		VoiceID voiceId;
		username = Text.standardize(message.getName());
		message.setName(username);
		String text = TextUtil.stripChatTags(message.getMessage());

		if (isChatMessageMuted(message)) return;

		VoiceSource source = voiceManager.getSource(speechTypeFor(message));

		try {
			if (isTwitchMessage(message)) {
				if (!config.twitchVoice().isEmpty()) {
					username = MagicUsernames.TWITCH;
				}
				distance = 0;
				voiceId = voiceManager.getVoiceIDFromUsername(username, source);
				text = textToSpeech.expandShortenedPhrases(text);

				log.debug("Twitch voice {} used for {}. ", voiceId, username);
			}
			else if (isChatInnerVoice(message)) {
				distance = 0;
				if (config.narrateExamine() && speechTypeFor(message) == SpeechType.EXAMINE) {
					username = MagicUsernames.NARRATOR;
					voiceId = voiceManager.getNarratorVoiceID();
				}
				else {
					username = MagicUsernames.LOCAL_USER;
					voiceId = voiceManager.getVoiceIDFromUsername(username, source);
				}
				text = textToSpeech.expandShortenedPhrases(text);
				text = TextUtil.renderLargeNumbers(text);

				log.debug("Inner voice {} used for {} for {}. ", voiceId, message.getType(), username);
			}
			else if (isChatOtherPlayerVoice(message)) {
				distance = config.distanceFadeEnabled()? getDistance(username) : 0;
				if (config.friendsVolumeBoost() > 0 && PluginHelper.isFriend(username)) {
					volumeBoost = config.friendsVolumeBoost();
				}
				String channelUsername = chatChannelUsername(message.getType());
				boolean hasCustomVoice = voiceManager.findActiveConfiguredVoice(username) != null;
				VoiceID channelVoice = channelUsername == null || hasCustomVoice ? null
					: voiceManager.findActiveConfiguredVoice(channelUsername);
				if (channelVoice != null) {
					username = channelUsername;
					voiceId = channelVoice;
				}
				else {
					voiceId = voiceManager.getVoiceIDFromUsername(username, source);
					voiceManager.rememberHeardPlayer(username, voiceId);
				}
				text = textToSpeech.expandShortenedPhrases(text);
				text = TextUtil.renderLargeNumbers(text);

				log.debug("Player voice {} used for {} for {}. ", voiceId, message.getType(), username);
			}
			else if (isChatSystemVoice(message.getType())) {
				distance = 0;
				text = Text.standardize(text);
				text = TextUtil.renderLargeNumbers(text);
				VoiceID narratorVoice = NARRATED_MESSAGE_TYPES.contains(message.getType())
					? voiceManager.findActiveConfiguredVoice(MagicUsernames.NARRATOR) : null;
				if (narratorVoice != null) {
					username = MagicUsernames.NARRATOR;
					voiceId = narratorVoice;
				}
				else {
					username = MagicUsernames.SYSTEM;
					voiceId = voiceManager.getVoiceIDFromUsername(username, source);
				}

				log.debug("System voice {} used for {} for {}. ", voiceId, message.getType(), username);
			}
			else {
				log.debug("ChatMessage ignored, didn't match innerVoice, otherPlayerVoice, or SystemVoice. name:{} type:{} message:{}",
					message.getName(), message.getType(), message.getMessage());
				return;
			}
		} catch (VoiceSelectionOutOfOption e) {
			log.debug("Voice Selection ran out of options. No suitable active voice found name:{} type:{} message:{}",
				message.getName(), message.getType(), message.getMessage());
			return;
		}

		text = TextUtil.removeNumericCommas(text);
		textToSpeech.speak(voiceId, text, distance, volumeBoost, username);
	}

	@Subscribe(priority=-100)
	private void onWidgetLoaded(WidgetLoaded event) {
		if (event.getGroupId() == InterfaceID.DIALOG_PLAYER) {
			if (!config.playerDialogEnabled()) return;
			VoiceSource source = voiceManager.getSource(SpeechType.PLAYER_DIALOG);
			// InvokeAtTickEnd to wait until the text has loaded in
			clientThread.invokeAtTickEnd(() -> {
				if (config.cutOffDialogOnSkip()) {
					textToSpeech.silenceQueue(MagicUsernames.DIALOG);
				}
				Widget textWidget = client.getWidget(ComponentID.DIALOG_PLAYER_TEXT);
				if (textWidget == null || textWidget.getText() == null) {
					log.error("Player dialog textWidget or textWidget.getText() is null");
					return;
				}
				log.trace("Player dialog textWidget detected:{}", textWidget.getText());
				String text = TextUtil.stripChatTags(textWidget.getText());
				if (config.dialogTextReplacementsEnabled()) {
					text = textToSpeech.expandShortenedPhrases(text);
				}
				VoiceID voiceID;
				try {
					voiceID = voiceManager.getVoiceIDFromUsername(MagicUsernames.LOCAL_USER, source);
				} catch (VoiceSelectionOutOfOption e) {
					log.debug("Voice Selection ran out of options for player dialog. No suitable active voice found.");
					return;
				}
				textToSpeech.speak(voiceID, text, 0, MagicUsernames.DIALOG);
			});
		} else if (event.getGroupId() == InterfaceID.DIALOG_NPC) {
			if (!config.npcDialogEnabled()) return;
			VoiceSource source = voiceManager.getSource(SpeechType.NPC_DIALOG);
			// InvokeAtTickEnd to wait until the text has loaded in
			clientThread.invokeAtTickEnd(() -> {
				if (config.cutOffDialogOnSkip()) {
					textToSpeech.silenceQueue(MagicUsernames.DIALOG);
				}
				Widget textWidget = client.getWidget(ComponentID.DIALOG_NPC_TEXT);
				Widget headModelWidget = client.getWidget(ComponentID.DIALOG_NPC_HEAD_MODEL);
				Widget npcNameWidget = client.getWidget(ComponentID.DIALOG_NPC_NAME);

				if (textWidget == null || textWidget.getText() == null) {
					log.error("NPC dialog textWidget or textWidget.getText() is null");
					return;
				}
				if (headModelWidget == null) {
					log.error("NPC head model textWidget is null");
					return;
				}
				if (npcNameWidget == null) {
					log.error("NPC name textWidget is null");
					return;
				}
				log.trace("NPC dialog textWidget detected:{}", textWidget.getText());

				String text = TextUtil.stripChatTags(textWidget.getText());
				if (config.dialogTextReplacementsEnabled()) {
					text = textToSpeech.expandShortenedPhrases(text);
				}
				String npcName = npcNameWidget.getText();
				int npcCompId = headModelWidget.getModelId();

				if (!muteManager.isNpcIdAllowed(npcCompId)) {
					log.debug("NPC Dialogue is muted. CompId:{} NPC name:{}", npcCompId, npcName);
					return;
				}

				VoiceID voiceID;
				try { voiceID = voiceManager.getVoiceIDFromNPCId(npcCompId, npcName, source); }
				catch (VoiceSelectionOutOfOption e) {
					log.debug("Voice Selection ran out of options for NPC dialog. No suitable active voice found NPC name:{}",
						npcName);
					return;
				}

				voiceManager.rememberHeardNpc(npcCompId, npcName, voiceID);
				textToSpeech.speak(voiceID, text, 0, MagicUsernames.DIALOG);
			});
		} else if (MESSAGE_BOX_TEXTS.containsKey(event.getGroupId())) {
			if (!config.npcDialogEnabled()) return;
			int textComponent = MESSAGE_BOX_TEXTS.get(event.getGroupId());
			clientThread.invokeAtTickEnd(() -> {
				if (config.cutOffDialogOnSkip()) {
					textToSpeech.silenceQueue(MagicUsernames.DIALOG);
				}
				Widget textWidget = client.getWidget(textComponent);
				if (textWidget == null || textWidget.isHidden() || textWidget.getText() == null) return;

				String text = Text.sanitizeMultilineText(textWidget.getText());
				if (text.isBlank()) return;
				if (config.dialogTextReplacementsEnabled()) {
					text = textToSpeech.expandShortenedPhrases(text);
				}

				VoiceID voiceID;
				try {
					voiceID = voiceManager.getNarratorVoiceID();
				} catch (VoiceSelectionOutOfOption e) {
					log.debug("Voice Selection ran out of options for a message box. No suitable active voice found.");
					return;
				}
				textToSpeech.speakNarration(voiceID, text, MagicUsernames.DIALOG);
			});
		}
	}

	@Subscribe
	private void onWidgetClosed(WidgetClosed event) {
		if (!config.cutOffDialogOnSkip()) return;
		int group = event.getGroupId();
		if (group == InterfaceID.DIALOG_NPC || group == InterfaceID.DIALOG_PLAYER || MESSAGE_BOX_TEXTS.containsKey(group)) {
			textToSpeech.silenceQueue(MagicUsernames.DIALOG);
		}
	}

	private static final Set<ChatMessageType> NARRATED_MESSAGE_TYPES = EnumSet.of(ChatMessageType.WELCOME, ChatMessageType.GAMEMESSAGE);

	private static final Map<Integer, Integer> MESSAGE_BOX_TEXTS = Map.of(
		net.runelite.api.gameval.InterfaceID.MESSAGEBOX, net.runelite.api.gameval.InterfaceID.Messagebox.TEXT,
		net.runelite.api.gameval.InterfaceID.OBJECTBOX, net.runelite.api.gameval.InterfaceID.Objectbox.TEXT,
		net.runelite.api.gameval.InterfaceID.OBJECTBOX_DOUBLE, net.runelite.api.gameval.InterfaceID.ObjectboxDouble.TEXT
	);

	@Subscribe(priority=-1)
	private void onOverheadTextChanged(OverheadTextChanged event) {
		if (!textToSpeech.isAnyEngineRunning()) return;

		if (event.getActor() instanceof NPC) {
			if (!config.npcOverheadEnabled()) return;
			VoiceSource source = voiceManager.getSource(SpeechType.NPC_OVERHEAD);
			if (isAreaDisabled()) return;
			NPC npc = (NPC) event.getActor();

			if (isBossNpc(npc)) return;
			if (isMasteringMixologyRewardMuted(npc)) return;
			if (BossRegions.inBossRegion(client)) return;
			if (!muteManager.isNpcAllowed(npc)) return;
			if (duplicateSuppressor.shouldSuppress("npc:" + npc.getName(), event.getOverheadText())) return;

			int distance = PluginHelper.getActorDistance(event.getActor());

			String text = TextUtil.stripChatTags(event.getOverheadText());
			if (config.dialogTextReplacementsEnabled()) {
				text = textToSpeech.expandShortenedPhrases(text);
			}

			VoiceID voiceID = null;
			try {
				voiceID = voiceManager.getVoiceIDFromNPCId(npc.getId(), npc.getName(), source);
				voiceManager.rememberHeardNpc(npc.getId(), npc.getName(), voiceID);
				textToSpeech.speak(voiceID, text, distance, npc.getName());
			} catch (VoiceSelectionOutOfOption e) {
				log.debug(
					"Voice Selection ran out of options for NPC. No suitable active voice found NPC ID:{} NPC name:{}",
					npc.getId(), npc.getName());
			}
		}
	}

	public static boolean isBossNpc(NPC npc) {
		NPCComposition composition = npc.getTransformedComposition();
		if (composition == null) composition = npc.getComposition();
		if (composition == null) return true;

		String hpHudName = composition.getStringValue(ParamID.NPC_HP_NAME);
		return hpHudName != null && !hpHudName.isEmpty();
	}

	public static boolean isChatInnerVoice(ChatMessage message) {
		switch (message.getType()) {
			case PUBLICCHAT:
			case FRIENDSCHAT:
			case CLAN_CHAT:
			case CLAN_GUEST_CHAT:
			case CLAN_GIM_CHAT:
				return Objects.equals(Text.standardize(message.getName()), getLocalPlayerUsername());
			case PRIVATECHATOUT:
			case ITEM_EXAMINE:
			case NPC_EXAMINE:
			case OBJECT_EXAMINE:
			case TRADEREQ:
				return true;
			default:
				return false;
		}
	}

	public static boolean isChatOtherPlayerVoice(ChatMessage message) {
		switch (message.getType()) {
			case PUBLICCHAT:
			case FRIENDSCHAT:
			case CLAN_CHAT:
			case CLAN_GUEST_CHAT:
			case CLAN_GIM_CHAT:
				return !Objects.equals(Text.standardize(message.getName()), getLocalPlayerUsername());
			case MODCHAT:
			case PRIVATECHAT:
			case MODPRIVATECHAT:
				//			case TRADEREQ:
				return true;
			default:
				return false;
		}
	}

	public static boolean isChatSystemVoice(ChatMessageType messageType) {
		switch (messageType) {
			case ENGINE:
			case LOGINLOGOUTNOTIFICATION:
			case BROADCAST:
			case IGNORENOTIFICATION:
			case CLAN_MESSAGE:
			case CLAN_GIM_MESSAGE:
			case CLAN_GUEST_MESSAGE:
			case CONSOLE:
			case TRADE:
			case PLAYERRELATED:
			case TENSECTIMEOUT:
			case WELCOME:
			case CLAN_CREATION_INVITATION:
			case CLAN_GIM_FORM_GROUP:
			case CLAN_GIM_GROUP_WITH:
			case GAMEMESSAGE:
				return true;
			default:
				return false;
		}
	}

	@CheckForNull
	private static String chatChannelUsername(ChatMessageType messageType) {
		switch (messageType) {
			case CLAN_CHAT:
				return MagicUsernames.CLAN_CHAT;
			case FRIENDSCHAT:
				return MagicUsernames.FRIENDS_CHAT;
			default:
				return null;
		}
	}

	private boolean isFriend(ChatMessage message) {
		String name = Text.standardize(message.getName());
		return !name.isEmpty() && client.isFriended(name, false);
	}

	private static boolean isTwitchMessage(ChatMessage message) {
		return "Twitch".equals(message.getSender());
	}

	private static String duplicateSourceKey(ChatMessage message) {
		switch (message.getType()) {
			case ITEM_EXAMINE:
			case NPC_EXAMINE:
			case OBJECT_EXAMINE:
				return "&examine";
			case TRADEREQ:
				return "tradereq:" + Text.standardize(message.getName());
			default:
				return MagicUsernames.SYSTEM;
		}
	}

	private static final Set<ChatMessageType> ALWAYS_MUTED_TYPES = Collections.unmodifiableSet(EnumSet.of(
		ChatMessageType.ENGINE,
		ChatMessageType.BROADCAST,
		ChatMessageType.IGNORENOTIFICATION,
		ChatMessageType.TRADE,
		ChatMessageType.PLAYERRELATED,
		ChatMessageType.TENSECTIMEOUT,
		ChatMessageType.CLAN_CREATION_INVITATION,
		ChatMessageType.CLAN_GIM_FORM_GROUP,
		ChatMessageType.CLAN_GIM_GROUP_WITH
	));

	public static boolean isAlwaysMuted(ChatMessageType type) {
		return ALWAYS_MUTED_TYPES.contains(type);
	}

	public boolean isChatMessageMuted(ChatMessage message) {
		if (message.getType() == ChatMessageType.AUTOTYPER) return true;
		// dialog messages are handled in onWidgetLoad
		if (message.getType() == ChatMessageType.DIALOG) return true;
		if (isAlwaysMuted(message.getType())) return true;

		if (config.friendsOnlyMode() && isChatOtherPlayerVoice(message) && !isFriend(message)) {
			log.trace("Muting message. Friends-only mode and sender is not a friend. Message:{}", message.getMessage());
			return true;
		}

		if (isTwitchMessage(message) && !config.twitchChatEnabled()) return true;

		// example: "::::::))))))" (no alpha numeric, muted)
		if (!TextUtil.containAlphaNumeric(message.getMessage())) {
			log.trace("Muting message. No alpha numeric characters. Message:{}", message.getMessage());
			return true;
		}
		// console messages seems to be errors and warnings from other plugins, mute
		if (message.getType() == ChatMessageType.CONSOLE) {
			log.trace("Muting console message. Message:{}", message.getMessage());
			return true;
		}

		if (isMessageTypeDisabledInConfig(message)) {
			log.debug("Muting message. Disabled message type {}. Message:{}", message.getType(), message.getMessage());
			return true;
		}

		if (isTooCrowded()) return true;

		if ((message.getType() == ChatMessageType.PUBLICCHAT || message.getType() == ChatMessageType.MODCHAT)
			&& isAreaDisabled()) {
			log.trace("Muting message. Area is disabled. Message:{}", message.getMessage());
			return true;
		}

		if (isMasteringMixologyMessageMuted(message)) {
			log.trace("Muting message. Mastering Mixology game message. Message:{}", message.getMessage());
			return true;
		}

		if (isSelfMuted(message)) {
			log.trace("Muting message. Self muted. Message:{}", message.getMessage());
			return true;
		}


		if (isMutingOthers(message)) {
			log.trace("Muting message. Muting others. Message:{}", message.getMessage());
			return true;
		}

		if (checkMuteLevelThreshold(message)) {
			log.trace("Muting message. Mute level threshold. Message:{}", message.getMessage());
			return true;
		}

		if (!muteManager.isUsernameAllowed(Text.standardize(Text.removeTags(message.getName())))) {
			log.trace("Muting message. Username is muted. Message:{}", message.getMessage());
			return true;
		}

		if (spamDetection.isSpam(message.getName(), message.getMessage())) {
			log.trace("Muting message. Spam detected. Message:{}", message.getMessage());
			return true;
		}

		//noinspection RedundantIfStatement
		if ((PluginHelper.isNPCChatMessage(message) || PluginHelper.isSystemMessage(message))
			&& duplicateSuppressor.shouldSuppress(duplicateSourceKey(message), message.getMessage())) {
			return true;
		}

		return false;
	}

	private boolean isTooCrowded() {
		Player localPlayer = client.getLocalPlayer();
		if (localPlayer == null) return false;

		long count = java.util.stream.StreamSupport.stream(
				client.getTopLevelWorldView().players().spliterator(), false)
			.filter(player -> player != localPlayer) // Exclude the local player themselves
			.filter(player -> player.getWorldLocation().distanceTo(localPlayer.getWorldLocation()) <=
				15) // For example, within 15 tiles
			.count();

		if (PluginHelper.getConfig().muteCrowds() > 0 && PluginHelper.getConfig().muteCrowds() < count) return true;
		log.debug("Number of players around: " + count);
		return false;
	}

	private boolean isAreaDisabled() {
		if (client.getLocalPlayer() == null) return false;
		//noinspection RedundantIfStatement
		if (config.muteGrandExchange() && inGrandExchange(client.getLocalPlayer().getWorldLocation())) return true;

		return false;
	}

	private boolean isMasteringMixologyMessageMuted(ChatMessage message) {
		if (!config.muteMasteringMixology() || message.getType() != ChatMessageType.GAMEMESSAGE) return false;
		if (client.getLocalPlayer() == null) return false;
		return inMasteringMixology(client.getLocalPlayer().getWorldLocation());
	}

	private boolean isMasteringMixologyRewardMuted(NPC npc) {
		return config.muteMasteringMixology() && npc.getId() == NpcID.MM_LAB_CONVEYOR_CHATTER;
	}

	public boolean isMessageTypeDisabledInConfig(ChatMessage message) {
		switch (message.getType()) {
			case CLAN_GIM_MESSAGE:
				return !config.groupIronmanChatEnabled() || !config.systemMesagesEnabled();
			case CLAN_MESSAGE:
				return !config.clanChatEnabled() || !config.systemMesagesEnabled();
			case CLAN_GUEST_MESSAGE:
				return !config.clanGuestChatEnabled() || !config.systemMesagesEnabled();
			default:
				return !speechTypeFor(message).isEnabled(config);
		}
	}

	public SpeechType speechTypeFor(ChatMessage message) {
		if (isTwitchMessage(message)) return SpeechType.TWITCH_CHAT;

		switch (message.getType()) {
			case PUBLICCHAT:
			case MODCHAT:
				return SpeechType.PUBLIC_CHAT;
			case PRIVATECHAT:
			case MODPRIVATECHAT:
				return SpeechType.PRIVATE_CHAT;
			case PRIVATECHATOUT:
				return SpeechType.PRIVATE_OUT_CHAT;
			case FRIENDSCHAT:
				return SpeechType.FRIENDS_CHAT;
			case CLAN_CHAT:
				return SpeechType.CLAN_CHAT;
			case CLAN_GUEST_CHAT:
				return SpeechType.CLAN_GUEST_CHAT;
			case CLAN_GIM_CHAT:
				return SpeechType.GROUP_IRONMAN_CHAT;
			case LOGINLOGOUTNOTIFICATION:
				return SpeechType.LOGIN_LOGOUT;
			case OBJECT_EXAMINE:
			case ITEM_EXAMINE:
			case NPC_EXAMINE:
				return SpeechType.EXAMINE;
			case TRADEREQ:
			case CHALREQ_CLANCHAT:
			case CHALREQ_FRIENDSCHAT:
			case CHALREQ_TRADE:
				return SpeechType.REQUESTS;
			default:
				return SpeechType.SYSTEM_MESSAGES;
		}
	}

	private boolean isSelfMuted(ChatMessage message) {
		//noinspection RedundantIfStatement
		if (config.muteSelf() && message.getName().equals(PluginHelper.getLocalPlayerUsername())) return true;
		return false;
	}

	private boolean isMutingOthers(ChatMessage message) {
		if (isNPCChatMessage(message) || isSystemMessage(message)) return false;
		return config.muteOthers() && !message.getName().equals(PluginHelper.getLocalPlayerUsername());
	}

	private boolean checkMuteLevelThreshold(ChatMessage message) {
		if (isNPCChatMessage(message) || isSystemMessage(message)) return false;
		if (Objects.equals(MagicUsernames.LOCAL_USER, message.getName())) return false;
		if (message.getType() == ChatMessageType.PRIVATECHAT) return false;
		if (message.getType() == ChatMessageType.MODPRIVATECHAT) return false;
		if (message.getType() == ChatMessageType.PRIVATECHATOUT) return false;
		if (message.getType() == ChatMessageType.FRIENDSCHAT) return false;
		if (message.getType() == ChatMessageType.CLAN_CHAT) return false;
		if (message.getType() == ChatMessageType.CLAN_GUEST_CHAT) return false;
		if (message.getType() == ChatMessageType.CLAN_GIM_CHAT) return false;
		if (isFriend(message)) return false;
		//noinspection RedundantIfStatement
		int level = getLevel(message.getName());
		if (level != 0 && level < config.muteLevelThreshold()) return true;


		return false;
	}


	private static int getGroupId(int component) {
		return component >> 16;
	}

	private static int getChildId(int component) {
		return component & '\uffff';
	}

}
