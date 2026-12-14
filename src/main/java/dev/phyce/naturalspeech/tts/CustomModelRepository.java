package dev.phyce.naturalspeech.tts;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import dev.phyce.naturalspeech.configs.NaturalSpeechRuntimeConfig;
import dev.phyce.naturalspeech.enums.ElevenLabsModel;
import dev.phyce.naturalspeech.enums.Gender;
import dev.phyce.naturalspeech.enums.SpeechEngine;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

/**
 * Piper voice models the user supplies themselves (a {@code .onnx} with its {@code .onnx.json} config).
 * They live in the {@value #FOLDER_NAME} folder next to the piper executable, either directly or one sub folder deep.
 * Nothing is downloaded: the folder is scanned on first use and on every {@link ModelRepository#refresh()}.
 */
@Slf4j
public class CustomModelRepository {

	public static final String FOLDER_NAME = "custom-models";

	// The model name becomes the first half of "model:id" voice IDs, so no ':' (ID separator) or ',' (list separator)
	private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9._-]+");
	private static final int MAX_SPEAKERS = 10000;

	private final NaturalSpeechRuntimeConfig runtimeConfig;
	private final Gson gson;
	// lower case names that custom models can't use: built-in packs, engine names and ElevenLabs model ids
	private final Set<String> reservedNames = new HashSet<>();

	// replaced as a whole on every scan, so other threads always read a complete result
	private volatile Scan scan;

	CustomModelRepository(NaturalSpeechRuntimeConfig runtimeConfig, Gson gson, Collection<String> builtInModelNames) {
		this.runtimeConfig = runtimeConfig;
		this.gson = gson;

		for (String name : builtInModelNames) reservedNames.add(name.toLowerCase(Locale.ROOT));
		for (SpeechEngine engine : SpeechEngine.values()) reservedNames.add(engine.name().toLowerCase(Locale.ROOT));
		for (ElevenLabsModel model : ElevenLabsModel.values()) reservedNames.add(model.getId().toLowerCase(Locale.ROOT));
	}

	public Path getFolder() {
		return runtimeConfig.getPiperPath().resolveSibling(FOLDER_NAME);
	}

	public List<CustomModel> getModels() {
		return current().models;
	}

	public List<String> getModelNames() {
		return new ArrayList<>(current().byName.keySet());
	}

	/**
	 * Why files in the folder were skipped, one readable message per problem.
	 */
	public List<String> getProblems() {
		return current().problems;
	}

	public boolean isCustomModel(String modelName) {
		return current().byName.containsKey(modelName);
	}

	@CheckForNull
	public CustomModel getModel(String modelName) {
		return current().byName.get(modelName);
	}

	@CheckForNull
	public ModelRepository.ModelLocal getModelLocal(String modelName) {
		CustomModel model = getModel(modelName);
		return model == null ? null : model.getModelLocal();
	}

	public synchronized void rescan() {
		scan = scanFolder(getFolder());
	}

	/**
	 * Deletes the model's files. Call {@link ModelRepository#refresh()} afterwards to rescan and update the panels.
	 */
	public void delete(String modelName) throws IOException {
		CustomModel model = getModel(modelName);
		if (model == null) return;

		for (Path file : model.getFiles()) {
			Files.deleteIfExists(file);
		}

		// a sub folder that only held this model goes too, Files.delete refuses folders that aren't empty
		Path folder = model.getFiles().get(0).getParent();
		if (!folder.equals(current().folder)) {
			try {
				Files.delete(folder);
			} catch (IOException e) {
				log.debug("Kept custom model folder {}: {}", folder, e.toString());
			}
		}
		log.info("Deleted custom voice pack {}", modelName);
	}

	private Scan current() {
		Scan current = scan;
		if (current == null) {
			synchronized (this) {
				if (scan == null) scan = scanFolder(getFolder());
				current = scan;
			}
		}
		return current;
	}

	private Scan scanFolder(Path folder) {
		List<CustomModel> models = new ArrayList<>();
		List<String> problems = new ArrayList<>();
		Set<String> takenNames = new HashSet<>();

		if (Files.isDirectory(folder)) {
			List<Path> onnxFiles = new ArrayList<>();
			try {
				collectOnnxFiles(folder, folder, true, onnxFiles, problems);
			} catch (IOException | RuntimeException e) {
				problems.add("Could not read " + folder + ": " + e.getMessage());
			}
			Collections.sort(onnxFiles);

			for (Path onnx : onnxFiles) {
				try {
					CustomModel model = loadModel(folder, onnx, takenNames, problems);
					takenNames.add(model.getModelName().toLowerCase(Locale.ROOT));
					models.add(model);
				} catch (InvalidModelException e) {
					problems.add(e.getMessage());
				} catch (RuntimeException e) {
					// never let one bad file break the scan
					problems.add(display(folder, onnx) + ": could not be loaded (" + e + ")");
				}
			}
		}

		for (String problem : problems) {
			log.warn("Custom voice pack problem: {}", problem);
		}
		if (!models.isEmpty() || !problems.isEmpty()) {
			log.info("Found {} custom voice pack(s) in {}", models.size(), folder);
		}

		Map<String, CustomModel> byName = new LinkedHashMap<>();
		for (CustomModel model : models) byName.put(model.getModelName(), model);
		return new Scan(folder, Collections.unmodifiableList(models), Collections.unmodifiableList(problems),
			Collections.unmodifiableMap(byName));
	}

	private void collectOnnxFiles(Path root, Path folder, boolean recurse, List<Path> onnxFiles, List<String> problems)
		throws IOException {
		try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
			for (Path entry : entries) {
				String fileName = entry.getFileName().toString();
				// hidden files, e.g. the "._voice.onnx" copies macOS leaves on some drives
				if (fileName.startsWith(".")) continue;

				if (Files.isDirectory(entry)) {
					if (recurse) collectOnnxFiles(root, entry, false, onnxFiles, problems);
				}
				else if (fileName.endsWith(ModelRepository.EXTENSION)) {
					onnxFiles.add(entry);
				}
				else if (fileName.endsWith(ModelRepository.MODEL_METADATA_EXTENSION)) {
					String onnxName = fileName.substring(0, fileName.length() - ".json".length());
					if (!Files.exists(entry.resolveSibling(onnxName))) {
						problems.add(display(root, entry) + ": no matching " + onnxName + " next to it.");
					}
				}
			}
		}
	}

	private CustomModel loadModel(Path root, Path onnx, Set<String> takenNames, List<String> problems)
		throws InvalidModelException {
		String shown = display(root, onnx);
		String fileName = onnx.getFileName().toString();
		String modelName = fileName.substring(0, fileName.length() - ModelRepository.EXTENSION.length());
		String lowerName = modelName.toLowerCase(Locale.ROOT);

		if (!VALID_NAME.matcher(modelName).matches()) {
			throw new InvalidModelException(shown + ": rename it using only letters, numbers, '-', '_' and '.'"
				+ " (the file name becomes the voice ID, e.g. my-voice:0).");
		}
		if (reservedNames.contains(lowerName)) {
			throw new InvalidModelException(shown + ": \"" + modelName + "\" is already the name of a built-in"
				+ " voice pack. Rename the .onnx and .onnx.json files.");
		}
		if (takenNames.contains(lowerName)) {
			throw new InvalidModelException(shown + ": another custom voice pack is already named \"" + modelName
				+ "\". Rename one of them.");
		}

		Path config = onnx.resolveSibling(modelName + ModelRepository.MODEL_METADATA_EXTENSION);
		String shownConfig = display(root, config);
		if (!Files.exists(config)) {
			throw new InvalidModelException(shown + ": missing " + config.getFileName()
				+ ". Put the voice's .onnx.json config next to it, with that name.");
		}
		if (!Files.isReadable(onnx)) {
			throw new InvalidModelException(shown + ": can't read the file. Check its permissions.");
		}
		if (!Files.isReadable(config)) {
			throw new InvalidModelException(shownConfig + ": can't read the file. Check its permissions.");
		}

		long size;
		try {
			size = Files.size(onnx);
		} catch (IOException e) {
			throw new InvalidModelException(shown + ": can't read the file (" + e.getMessage() + ").");
		}
		if (size == 0) {
			throw new InvalidModelException(shown + ": the file is empty.");
		}

		JsonObject json;
		try (Reader reader = Files.newBufferedReader(config, StandardCharsets.UTF_8)) {
			json = gson.fromJson(reader, JsonObject.class);
		} catch (IOException | RuntimeException e) {
			throw new InvalidModelException(shownConfig + ": not valid JSON (" + e.getMessage() + ").");
		}
		if (json == null) {
			throw new InvalidModelException(shownConfig + ": the file is empty.");
		}

		int numSpeakers = readInt(json, "num_speakers", -1);
		if (numSpeakers < 1 || !json.has("phoneme_id_map")) {
			throw new InvalidModelException(shownConfig + ": not a Piper voice config"
				+ " (it needs num_speakers and phoneme_id_map).");
		}
		if (numSpeakers > MAX_SPEAKERS) {
			throw new InvalidModelException(shownConfig + ": num_speakers is " + numSpeakers
				+ ", more than the " + MAX_SPEAKERS + " supported.");
		}

		JsonElement audio = json.get("audio");
		int sampleRate = audio != null && audio.isJsonObject()
			? readInt(audio.getAsJsonObject(), "sample_rate", AudioPlayer.DEFAULT_SAMPLE_RATE)
			: AudioPlayer.DEFAULT_SAMPLE_RATE;
		if (sampleRate <= 0) {
			throw new InvalidModelException(shownConfig + ": audio.sample_rate must be a positive number.");
		}

		List<Path> files = new ArrayList<>(List.of(onnx, config));
		ModelRepository.VoiceMetadata[] voices = readVoices(modelName, json, numSpeakers);

		// optional speaker names and genders, in the same .metadata.json format as the built-in packs
		Path metadata = onnx.resolveSibling(modelName + ModelRepository.METADATA_EXTENSION);
		if (Files.exists(metadata)) {
			files.add(metadata);
			try {
				voices = readMetadata(modelName, metadata, numSpeakers);
			} catch (InvalidModelException e) {
				problems.add(display(root, metadata) + ": " + e.getMessage()
					+ " Using the speakers from " + config.getFileName() + " instead.");
			}
		}

		ModelRepository.ModelLocal modelLocal =
			new ModelRepository.ModelLocal(modelName, onnx.toFile(), config.toFile(), voices, sampleRate);
		String memorySize = String.format("size: %dMB", Math.max(1, Math.round(size / (1024.0 * 1024.0))));
		return new CustomModel(modelName, describe(json, voices.length), memorySize, modelLocal,
			Collections.unmodifiableList(files));
	}

	private static ModelRepository.VoiceMetadata[] readVoices(String modelName, JsonObject json, int numSpeakers) {
		Map<Integer, String> speakerNames = new TreeMap<>();
		JsonElement speakerIdMap = json.get("speaker_id_map");
		if (speakerIdMap != null && speakerIdMap.isJsonObject()) {
			for (Map.Entry<String, JsonElement> entry : speakerIdMap.getAsJsonObject().entrySet()) {
				try {
					speakerNames.putIfAbsent(entry.getValue().getAsInt(), entry.getKey());
				} catch (RuntimeException ignored) {
					// not a number, piper would reject it too
				}
			}
		}

		// Single speaker models get piper id -1, which leaves speaker_id out of the request (like the built-in packs)
		if (numSpeakers == 1) {
			String name = speakerNames.size() == 1 ? speakerNames.values().iterator().next() : modelName;
			return new ModelRepository.VoiceMetadata[] {voice(modelName, name, Gender.OTHER, -1)};
		}

		ModelRepository.VoiceMetadata[] voices = new ModelRepository.VoiceMetadata[numSpeakers];
		for (int id = 0; id < numSpeakers; id++) {
			voices[id] = voice(modelName, speakerNames.getOrDefault(id, "Speaker " + id), Gender.OTHER, id);
		}
		return voices;
	}

	private ModelRepository.VoiceMetadata[] readMetadata(String modelName, Path metadata, int numSpeakers)
		throws InvalidModelException {
		ModelRepository.VoiceMetadata[] voices;
		try (Reader reader = Files.newBufferedReader(metadata, StandardCharsets.UTF_8)) {
			voices = gson.fromJson(reader, new TypeToken<ModelRepository.VoiceMetadata[]>() {
			}.getType());
		} catch (IOException | RuntimeException e) {
			throw new InvalidModelException("not valid JSON (" + e.getMessage() + ").");
		}
		if (voices == null || voices.length == 0) {
			throw new InvalidModelException("no speakers listed.");
		}

		for (ModelRepository.VoiceMetadata voice : voices) {
			if (voice == null || voice.getName() == null) {
				throw new InvalidModelException("every speaker needs a name.");
			}
			int id = voice.getPiperVoiceID();
			boolean validId = numSpeakers == 1 ? id == -1 : id >= 0 && id < numSpeakers;
			if (!validId) {
				throw new InvalidModelException("\"" + voice.getName() + "\" has piperVoiceID " + id + ", use "
					+ (numSpeakers == 1 ? "-1 for a single speaker model." : "0 to " + (numSpeakers - 1) + "."));
			}
			if (voice.getGender() == null) voice.setGender(Gender.OTHER);
			voice.setModelName(modelName);
		}
		return voices;
	}

	private static ModelRepository.VoiceMetadata voice(String modelName, String name, Gender gender, int piperVoiceID) {
		ModelRepository.VoiceMetadata voice = new ModelRepository.VoiceMetadata();
		voice.setModelName(modelName);
		voice.setName(name);
		voice.setGender(gender);
		voice.setPiperVoiceID(piperVoiceID);
		return voice;
	}

	private static String describe(JsonObject json, int voiceCount) {
		StringBuilder description = new StringBuilder("Custom voice pack. ");

		JsonElement language = json.get("language");
		if (language != null && language.isJsonObject()) {
			String name = readString(language.getAsJsonObject(), "name_english");
			String country = readString(language.getAsJsonObject(), "country_english");
			if (name != null) {
				description.append(name);
				if (country != null) description.append(" (").append(country).append(")");
				description.append(". ");
			}
		}

		description.append(voiceCount).append(voiceCount == 1 ? " voice." : " voices.");
		// shown in html labels and tooltips
		return description.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private static int readInt(JsonObject json, String key, int fallback) {
		JsonElement element = json.get(key);
		if (element == null || element.isJsonNull()) return fallback;
		try {
			return element.getAsInt();
		} catch (RuntimeException e) {
			return -1;
		}
	}

	@CheckForNull
	private static String readString(JsonObject json, String key) {
		JsonElement element = json.get(key);
		if (element == null || !element.isJsonPrimitive()) return null;
		String value = element.getAsString().trim();
		return value.isEmpty() ? null : value;
	}

	private static String display(Path root, Path file) {
		return root.relativize(file).toString();
	}

	@Value
	public static class CustomModel {
		String modelName;
		String description;
		String memorySize;
		ModelRepository.ModelLocal modelLocal;
		// .onnx, .onnx.json and the optional .metadata.json
		List<Path> files;
	}

	@Value
	private static class Scan {
		Path folder;
		List<CustomModel> models;
		List<String> problems;
		Map<String, CustomModel> byName;
	}

	private static class InvalidModelException extends Exception {
		InvalidModelException(String message) {
			super(message);
		}
	}
}
