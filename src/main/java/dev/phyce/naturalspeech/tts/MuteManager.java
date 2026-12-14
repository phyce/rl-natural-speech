package dev.phyce.naturalspeech.tts;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.NPC;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;

@Slf4j
@Singleton
public class MuteManager {

	private static final String KEY_USERNAME_LISTEN_LIST = "usernameListenList";
	private static final String KEY_LISTEN_MODE = "listenMode";
	private final List<String> usernameListenList = new ArrayList<>();
	private static final String KEY_USERNAME_MUTE_LIST = "usernameMuteList";
	private final List<String> usernameMuteList = new ArrayList<>();


	private static final String KEY_NPC_ID_LISTEN_LIST = "npcIdListenList";

	// WARNING: Most List.remove List.get have overloads for using index,
	// Can easily use List.remove(int index) accidentally
	// When we want to use List.remove(Integer value)
	private final List<Integer> npcIdListenList = new ArrayList<>();
	private static final String KEY_NPC_ID_MUTE_LIST = "npcIdMuteList";
	private final List<Integer> npcIdMuteList = new ArrayList<>();

	private final ConfigManager configManager;
	private final List<Runnable> changeListeners = new CopyOnWriteArrayList<>();

	@Getter
	private boolean listenMode = false;

	@Inject
	public MuteManager(ConfigManager configManager) {
		this.configManager = configManager;

		loadConfig();
	}

	public boolean isNpcAllowed(NPC npc) {
		if (listenMode) {
			return isNpcListened(npc);
		} else {
			return isNpcUnmuted(npc);
		}
	}
	public boolean isNpcIdAllowed(Integer npcId) {
		if (listenMode) {
			return npcIdListenList.contains(npcId);
		} else {
			return !npcIdMuteList.contains(npcId);
		}
	}

	public boolean isNpcListened(NPC npc) {
		int npcId = npc.getId();
		int compId = npc.getComposition().getId();

		return npcIdListenList.contains(npcId) || npcIdListenList.contains(compId);
	}

	public boolean isNpcUnmuted(NPC npc) {
		int npcId = npc.getId();
		int compId = npc.getComposition().getId();

		return !npcIdMuteList.contains(npcId) && !npcIdMuteList.contains(compId);
	}

	public boolean isUsernameAllowed(String standardized_username) {
		if (listenMode) {
			return isUsernameListened(standardized_username);
		} else {
			return isUsernameUnmuted(standardized_username);
		}
	}

	public boolean isUsernameUnmuted(String standardActorName) {
		return !usernameMuteList.contains(standardActorName);
	}

	public boolean isUsernameListened(String standardActorName) {
		return usernameListenList.contains(standardActorName);
	}

	public void setListenMode(boolean listenMode) {
		this.listenMode = listenMode;
		changed();
	}

	public void muteNpcId(Integer npcId) {
		npcIdMuteList.remove(npcId); // de-duplicate
		npcIdMuteList.add(npcId);
		changed();
	}

	public void muteNpc(@NonNull NPC npc) {
		muteNpcId(npc.getId());
		muteNpcId(npc.getComposition().getId());
		// deprecating muting NPC names
		log.trace("Muting NpcId:{} CompID:{}",
			npc.getId(), npc.getComposition().getId());
	}

	public void unmuteNpc(@NonNull NPC npc) {
		unmuteNpcId(npc.getId());
		unmuteNpcId(npc.getComposition().getId());
		log.trace("Unmuting NpcId:{} CompID:{}",
			npc.getId(), npc.getComposition().getId());
	}

	public void listenNpc(NPC npc) {
		int npcId = npc.getId();
		int compId = npc.getComposition().getId();

		listenNpcId(npcId);
		listenNpcId(compId);
	}

	public void unlistenNpc(NPC npc) {
		int npcId = npc.getId();
		int compId = npc.getComposition().getId();

		unlistenNpcId(npcId);
		unlistenNpcId(compId);
	}

	public void unmuteNpcId(Integer npcId) {
		npcIdMuteList.remove(npcId);
		changed();
	}

	public void listenNpcId(Integer npcId) {
		npcIdListenList.remove(npcId); // de-duplicate
		npcIdListenList.add(npcId);
		changed();
	}

	public void unlistenNpcId(Integer npcId) {
		npcIdListenList.remove(npcId);
		changed();
	}

	public void muteUsername(String username) {
		usernameMuteList.remove(username); // de-duplicate
		usernameMuteList.add(username);
		changed();
	}

	public void unmuteUsername(String username) {
		usernameMuteList.remove(username);
		changed();
	}

	public void listenUsername(String username) {
		usernameListenList.remove(username); // de-duplicate
		usernameListenList.add(username);
		changed();
	}

	public void unlistenUsername(String username) {
		usernameListenList.remove(username);
		changed();
	}

	public void clearListens() {
		this.npcIdListenList.clear();
		this.usernameListenList.clear();
		changed();
	}

	//<editor-fold desc="> Lists for the panel">
	public List<String> getMutedUsernames() {
		return new ArrayList<>(usernameMuteList);
	}

	public List<String> getListenedUsernames() {
		return new ArrayList<>(usernameListenList);
	}

	public List<Integer> getMutedNpcIds() {
		return new ArrayList<>(npcIdMuteList);
	}

	public List<Integer> getListenedNpcIds() {
		return new ArrayList<>(npcIdListenList);
	}

	/**
	 * Runs after every change to the lists or the listen mode, on the thread that made the change.
	 */
	public void addChangeListener(Runnable listener) {
		changeListeners.add(listener);
	}

	public void removeChangeListener(Runnable listener) {
		changeListeners.remove(listener);
	}

	private void changed() {
		// save straight away instead of only on shutdown, so a crash or client kill keeps them
		saveConfig();
		for (Runnable listener : changeListeners) {
			listener.run();
		}
	}
	//</editor-fold>

	public void saveConfig() {
		saveUsernameConfig();
		saveNpcIdConfig();
		saveListenModeConfig();
	}



	public void loadConfig() {
		loadUsernameConfig();
		loadNpcIdConfig();
		loadListenModeConfig();
	}

	private void saveListenModeConfig() {
		configManager.setConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_LISTEN_MODE, listenMode);
	}


	private void saveNpcIdConfig() {
		configManager.setConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_NPC_ID_LISTEN_LIST,
			Text.toCSV(npcIdListenList
				.stream()
				.map(Object::toString)
				.collect(Collectors.toList()))
		);
		configManager.setConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_NPC_ID_MUTE_LIST,
			Text.toCSV(npcIdMuteList
				.stream()
				.map(Object::toString)
				.collect(Collectors.toList()))
		);
	}

	private void saveUsernameConfig() {
		configManager.setConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_USERNAME_LISTEN_LIST,
			Text.toCSV(usernameListenList));
		configManager.setConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_USERNAME_MUTE_LIST,
			Text.toCSV(usernameMuteList));
	}

	private void loadListenModeConfig() {
		String result = configManager.getConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_LISTEN_MODE);
		if (result != null) {
			listenMode = Boolean.parseBoolean(result);
		} else {
			listenMode = false;
		}
	}


	private void loadNpcIdConfig() {
		{
			npcIdListenList.clear();
			String result = configManager.getConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_NPC_ID_LISTEN_LIST);
			if (result != null) {
				npcIdListenList.addAll(
					Text.fromCSV(result)
						.stream()
						.map(Integer::parseInt)
						.collect(Collectors.toList())
				);
			}
		}

		{
			npcIdMuteList.clear();
			String result = configManager.getConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_NPC_ID_MUTE_LIST);
			if (result != null) {
				npcIdMuteList.addAll(
					Text.fromCSV(result)
						.stream()
						.map(Integer::parseInt)
						.collect(Collectors.toList())
				);
			}
		}
	}

	private void loadUsernameConfig() {
		{
			usernameListenList.clear();
			String result = configManager.getConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_USERNAME_LISTEN_LIST);
			if (result != null) {
				usernameListenList.addAll(Text.fromCSV(result));

			}
		}

		{
			usernameMuteList.clear();
			String result = configManager.getConfiguration(NaturalSpeechConfig.CONFIG_GROUP, KEY_USERNAME_MUTE_LIST);
			if (result != null) {
				usernameMuteList.addAll(Text.fromCSV(result));
			}
		}
	}
}
