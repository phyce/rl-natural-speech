package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.tts.AudioFolder;
import dev.phyce.naturalspeech.tts.AudioPlayer;
import dev.phyce.naturalspeech.tts.AudioQueue;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.PlaybackGate;
import dev.phyce.naturalspeech.tts.SpeechFailureListener;
import dev.phyce.naturalspeech.tts.SpeechSpeed;
import dev.phyce.naturalspeech.tts.VoiceID;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.ToIntFunction;
import javax.annotation.CheckForNull;
import lombok.Getter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

@Slf4j
public class ElevenLabsEngine {
	private static final HttpUrl SPEECH_URL = HttpUrl.get("https://api.elevenlabs.io/v1/text-to-speech");
	private static final String OUTPUT_FORMAT = "pcm_22050";
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
	private static final int MAX_PENDING_TASKS = 10;
	private static final int HTTP_TOO_MANY_REQUESTS = 429;
	private static final long TOO_MANY_REQUESTS_PAUSE_MILLIS = TimeUnit.SECONDS.toMillis(10);

	@Getter
	private final ConcurrentHashMap<String, AudioQueue> namedAudioQueueMap = new ConcurrentHashMap<>();
	private final ConcurrentLinkedQueue<SpeechTask> taskQueue = new ConcurrentLinkedQueue<>();
	private static final String PRELOAD_QUEUE = "preload";

	private final ConcurrentLinkedQueue<SpeechTask> unfinishedTasks = new ConcurrentLinkedQueue<>();
	private final AtomicReference<Call> activeCall = new AtomicReference<>();
	private final AudioPlayer audioPlayer;
	private final ExecutorService synthesisExecutor;
	private final ExecutorService playbackExecutor;

	private final OkHttpClient httpClient;
	private final Gson gson;
	private final NaturalSpeechConfig config;
	private final ElevenLabsCache cache;
	private final PlaybackGate playbackGate;
	private final ToIntFunction<String> currentGeneration;
	private final ElevenLabsErrorNotice errorNotice;
	private volatile long pausedUntilMillis = 0;

	public ElevenLabsEngine(OkHttpClient httpClient, Gson gson, NaturalSpeechConfig config, ElevenLabsCache cache,
							PlaybackGate playbackGate, ToIntFunction<String> currentGeneration, ElevenLabsErrorNotice errorNotice) {
		this.httpClient = httpClient.newBuilder()
			.readTimeout(30, TimeUnit.SECONDS)
			.build();
		this.gson = gson;
		this.config = config;
		this.cache = cache;
		this.playbackGate = playbackGate;
		this.audioPlayer = new AudioPlayer(playbackGate);
		this.currentGeneration = currentGeneration;
		this.errorNotice = errorNotice;

		synthesisExecutor = Executors.newSingleThreadExecutor(
			new ThreadFactoryBuilder().setNameFormat("ElevenLabs synthesis").setDaemon(true).build());
		playbackExecutor = Executors.newCachedThreadPool(
			new ThreadFactoryBuilder().setNameFormat("ElevenLabs AudioPlayer %d").setDaemon(true).build());
	}

	public void speak(String text, VoiceID voiceID, float volume, String audioQueueName, int generation, boolean narration,
					  @CheckForNull AudioFolder bookAudio, @CheckForNull SpeechFailureListener failureListener) {
		if (taskQueue.size() > MAX_PENDING_TASKS) {
			log.info("Cleared ElevenLabs queue because queue size is too large. (more than {})", MAX_PENDING_TASKS);
			taskQueue.removeIf(task -> !MagicUsernames.BOOK.equals(task.getAudioQueueName()));
			unfinishedTasks.removeIf(task -> !MagicUsernames.BOOK.equals(task.getAudioQueueName()));
		}

		SpeechTask task = new SpeechTask(text, voiceID, volume, audioQueueName, generation, narration, bookAudio, failureListener);
		unfinishedTasks.add(task);
		taskQueue.add(task);
		synthesisExecutor.execute(this::processSpeechTask);
	}

	public void preload(String text, VoiceID voiceID, AudioFolder bookAudio) {
		SpeechTask task = new SpeechTask(text, voiceID, 0, PRELOAD_QUEUE, -1, true, bookAudio, null);
		synthesisExecutor.execute(() -> {
			try {
				synthesize(task);
			} catch (TooManyRequestsException e) {
				log.debug("Skipped preparing a book, too many requests");
			}
		});
	}

	private void processSpeechTask() {
		SpeechTask task = taskQueue.poll();
		if (task == null) return;

		try {
			synthesizeAndQueue(task);
		} finally {
			unfinishedTasks.remove(task);
		}
	}

	private void synthesizeAndQueue(SpeechTask task) {
		if (isStale(task)) return;

		byte[] audioClip;
		try {
			audioClip = synthesize(task);
		} catch (TooManyRequestsException e) {
			log.debug("Skipped an ElevenLabs line, too many requests");
			if (task.getFailureListener() != null && !isStale(task)) task.getFailureListener().onTooManyRequests(pausedUntilMillis);
			return;
		}
		if (audioClip == null) {
			if (task.getFailureListener() != null && !isStale(task)) task.getFailureListener().onFailed();
			return;
		}
		if (audioClip.length == 0) return;

		if (isStale(task)) {
			log.trace("Dropping stale audio for {} (gen {} != current {})",
				task.getAudioQueueName(), task.getGeneration(), currentGeneration.applyAsInt(task.getAudioQueueName()));
			return;
		}

		AudioQueue audioQueue =
			namedAudioQueueMap.computeIfAbsent(task.getAudioQueueName(), audioQueueName -> new AudioQueue());
		audioQueue.queue.add(new AudioQueue.AudioTask(audioClip, task.getVolume(), task.isNarration()));
		startPlayback(task.getAudioQueueName(), audioQueue);
	}

	private boolean isStale(SpeechTask task) {
		return task.getGeneration() >= 0 && task.getGeneration() != currentGeneration.applyAsInt(task.getAudioQueueName());
	}

	@CheckForNull
	private byte[] synthesize(SpeechTask task) throws TooManyRequestsException {
		String model = task.getVoiceID().getModelName();
		Float speed = SpeechSpeed.elevenLabsSpeed(config.elevenLabsSpeed());
		String cacheKey = String.join("|", model, OUTPUT_FORMAT, task.getVoiceID().getId(), task.getText());
		if (speed != null) cacheKey = "speed=" + speed + "|" + cacheKey;

		AudioFolder savedAudio = savedAudioFor(task);
		if (savedAudio != null) {
			byte[] saved = savedAudio.get(cacheKey);
			if (saved != null) return saved;
		}

		byte[] audioClip = request(task, model, speed);
		if (audioClip != null && savedAudio != null) {
			savedAudio.put(cacheKey, audioClip);
		}
		return audioClip;
	}

	@CheckForNull
	private AudioFolder savedAudioFor(SpeechTask task) {
		if (task.getBookAudio() != null) return task.getBookAudio();
		return config.elevenLabsCacheEnabled() ? cache : null;
	}

	@CheckForNull
	private byte[] request(SpeechTask task, String model, @CheckForNull Float speed) throws TooManyRequestsException {
		String apiKey = config.elevenLabsApiKey().trim();
		if (apiKey.isEmpty()) return null;

		if (System.currentTimeMillis() < pausedUntilMillis) throw new TooManyRequestsException();

		JsonObject body = new JsonObject();
		body.addProperty("text", task.getText());
		body.addProperty("model_id", model);
		if (speed != null) {
			JsonObject voiceSettings = new JsonObject();
			voiceSettings.addProperty("speed", speed);
			body.add("voice_settings", voiceSettings);
		}

		HttpUrl url = SPEECH_URL.newBuilder()
			.addPathSegment(task.getVoiceID().getId())
			.addQueryParameter("output_format", OUTPUT_FORMAT)
			.build();

		Request request = new Request.Builder()
			.url(url)
			.header("xi-api-key", apiKey)
			.post(RequestBody.create(JSON, gson.toJson(body)))
			.build();

		Call call = httpClient.newCall(request);
		activeCall.set(call);
		try (Response response = call.execute()) {
			ResponseBody responseBody = response.body();
			if (!response.isSuccessful() || responseBody == null) {
				reportHttpFailure(task, model, response.code(), responseBody == null ? "" : responseBody.string());
				if (response.code() == HTTP_TOO_MANY_REQUESTS) throw new TooManyRequestsException();
				return null;
			}
			byte[] audioClip = responseBody.bytes();
			errorNotice.reset();
			return audioClip;
		} catch (IOException e) {
			if (!call.isCanceled()) {
				errorNotice.error("ElevenLabs error: " + ElevenLabsErrors.describe(e), null,
					requestDetails(task, model) + "\n" + e);
			}
			return null;
		} finally {
			activeCall.compareAndSet(call, null);
		}
	}

	private void reportHttpFailure(SpeechTask task, String model, int code, String body) {
		if (code == HTTP_TOO_MANY_REQUESTS) {
			pausedUntilMillis = System.currentTimeMillis() + TOO_MANY_REQUESTS_PAUSE_MILLIS;
		}
		body = errorNotice.redact(body);
		String details = requestDetails(task, model);
		if (!body.isBlank()) {
			details += "\nResponse: " + ElevenLabsErrors.oneLine(body, ElevenLabsErrors.MAX_BODY_LENGTH);
		}

		errorNotice.error(ElevenLabsErrors.httpFailure(gson, "ElevenLabs error", code, body),
			ElevenLabsErrors.playerMessage(gson, code, body), details);
	}

	private static String requestDetails(SpeechTask task, String model) {
		return "Voice ID: " + task.getVoiceID().getId()
			+ "\nModel: " + model
			+ "\nText length: " + task.getText().length() + " characters";
	}

	private void startPlayback(String queueName, AudioQueue audioQueue) {
		synchronized (audioQueue) {
			if (audioQueue.isPlaying()) return;
			audioQueue.setPlaying(true);
		}

		playbackExecutor.execute(() -> {
			while (true) {
				try (PlaybackGate.Hold ignored = playbackGate.acquire(queueName)) {
					AudioQueue.AudioTask task;
					synchronized (audioQueue) {
						task = audioQueue.queue.poll();
						if (task == null) {
							audioQueue.setPlaying(false);
							return;
						}
					}
					audioPlayer.playClip(task.getAudioClip(), task.getVolume(), queueName, task.isNarration());
				}
			}
		});
	}

	public void clearCache() {
		synthesisExecutor.execute(cache::clear);
	}

	public int pendingAudioCount() {
		int total = taskQueue.size();
		for (AudioQueue audioQueue : namedAudioQueueMap.values()) {
			total += audioQueue.queue.size();
		}
		return total;
	}

	public int pendingAudioCount(String queueName) {
		int total = (int) unfinishedTasks.stream().filter(task -> queueName.equals(task.getAudioQueueName())).count();
		AudioQueue audioQueue = namedAudioQueueMap.get(queueName);
		return audioQueue == null ? total : total + audioQueue.queue.size();
	}

	public boolean isPlaying(String queueName) {
		AudioQueue audioQueue = namedAudioQueueMap.get(queueName);
		return audioQueue != null && audioQueue.isPlaying();
	}

	public void silenceQueue(String queueName) {
		taskQueue.removeIf(task -> queueName.equals(task.getAudioQueueName()));
		unfinishedTasks.removeIf(task -> queueName.equals(task.getAudioQueueName()));
		AudioQueue audioQueue = namedAudioQueueMap.get(queueName);
		if (audioQueue != null) {
			audioQueue.queue.clear();
		}
		audioPlayer.stopQueue(queueName);
	}

	public void clearQueue() {
		taskQueue.clear();
		unfinishedTasks.clear();
		namedAudioQueueMap.values().forEach(audioQueue -> audioQueue.queue.clear());
	}

	public void stop() {
		clearQueue();

		Call call = activeCall.getAndSet(null);
		if (call != null) call.cancel();

		synthesisExecutor.shutdownNow();
		playbackExecutor.shutdownNow();
		audioPlayer.stop();
	}

	@Value
	private static class SpeechTask {
		String text;
		VoiceID voiceID;
		float volume;
		String audioQueueName;
		int generation;
		boolean narration;
		@CheckForNull
		AudioFolder bookAudio;
		@CheckForNull
		SpeechFailureListener failureListener;
	}

	private static class TooManyRequestsException extends Exception {}
}
