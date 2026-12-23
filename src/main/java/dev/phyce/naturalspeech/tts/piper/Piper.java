package dev.phyce.naturalspeech.tts.piper;

import dev.phyce.naturalspeech.tts.AudioPlayer;
import dev.phyce.naturalspeech.tts.AudioQueue;
import dev.phyce.naturalspeech.tts.ModelRepository;
import dev.phyce.naturalspeech.tts.PlaybackGate;
import dev.phyce.naturalspeech.tts.VoiceID;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.ToIntFunction;
import javax.annotation.CheckForNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;

// Renamed from TTSModel
@Slf4j
public class Piper {
	@Getter
	private final Map<Long, PiperProcess> processMap = new ConcurrentHashMap<>();
	@Getter
	private final ConcurrentHashMap<String, AudioQueue> namedAudioQueueMap = new ConcurrentHashMap<>();
	private final LinkedBlockingQueue<PiperTask> piperTaskQueue = new LinkedBlockingQueue<>();
	private final ConcurrentLinkedQueue<PiperTask> unfinishedTasks = new ConcurrentLinkedQueue<>();
	private boolean audioQueued = false;
	private final AudioPlayer audioPlayer;

	@Getter
	private final ModelRepository.ModelLocal modelLocal;
	@Getter
	private final Path piperPath;
	private final Thread processPiperTaskThread;
	private final Thread processAudioQueueThread;

	private final List<PiperProcessLifetimeListener> piperProcessLifetimeListeners = new ArrayList<>();

	/**
	 * Create a piper and immediately start
	 *
	 * @throws IOException if piper fails to start an IOException will be thrown. (because stdin cannot be opened).
	 */
	public static Piper start(ModelRepository.ModelLocal modelLocal, Path piperPath, int instanceCount)
		throws IOException {
		return new Piper(modelLocal, piperPath, instanceCount, queueName -> -1, PlaybackGate.disabled(), null);
	}

	public static Piper start(ModelRepository.ModelLocal modelLocal, Path piperPath, int instanceCount,
		ToIntFunction<String> currentGeneration, PlaybackGate playbackGate, @CheckForNull Float lengthScale) throws IOException {
		return new Piper(modelLocal, piperPath, instanceCount, currentGeneration, playbackGate, lengthScale);
	}

	private final ToIntFunction<String> currentGeneration;
	private final PlaybackGate playbackGate;
	@CheckForNull
	private final Float lengthScale;

	private Piper(ModelRepository.ModelLocal modelLocal, Path piperPath, int instanceCount,
		ToIntFunction<String> currentGeneration, PlaybackGate playbackGate, @CheckForNull Float lengthScale) throws IOException {
		this.modelLocal = modelLocal;
		this.piperPath = piperPath;
		this.currentGeneration = currentGeneration;
		this.playbackGate = playbackGate;
		this.lengthScale = lengthScale;

		audioPlayer = new AudioPlayer(playbackGate);

		startMore(instanceCount);

		processPiperTaskThread =
			new Thread(this::processPiperTask, String.format("[%s] Piper::processPiperTask Thread", this));
		processPiperTaskThread.start();

		processAudioQueueThread =
			new Thread(this::processAudioQueue, String.format("[%s] Piper::processAudioQueue Thread", this));
		processAudioQueueThread.start();
	}

	public void startMore(int instanceCount) throws IOException {
		//Instance count should not be more than 2
		for (int index = 0; index < instanceCount; index++) {
			PiperProcess process;
			try {
				process = PiperProcess.start(piperPath, modelLocal.getOnnx().toPath(), lengthScale);
				triggerOnPiperProcessStart(process);
			} catch (IOException e) {
				// clean-up stray instances before throwing
				processMap.forEach((pid, piperProcess) -> piperProcess.stop());
				processMap.clear();
				throw e;
			}
			process.onExit().thenAccept(p -> {
				triggerOnPiperProcessExit(p);
			});
			processMap.put(process.getPid(), process);
		}
	}

	//Process message queue
	public void processPiperTask() {
		while (!processPiperTaskThread.isInterrupted()) {
			PiperTask task;
			try {
				task = piperTaskQueue.take();
			} catch (InterruptedException e) {
				return; // just exit on interrupt
			}

			if (processMap.isEmpty()) {
			}

			// using iterator to loop, so if an invalid PiperProcess is found we can remove.
			Iterator<Map.Entry<Long, PiperProcess>> iter = processMap.entrySet().iterator();
			while (iter.hasNext()) {
				PiperProcess process = iter.next().getValue();

				if (!process.isAlive()) {
					iter.remove();
					triggerOnPiperProcessCrash(process);
					continue;
				}

				if (!process.getPiperLocked().get()) {
					byte[] audioClip;
					try {
						triggerOnPiperProcessBusy(process);
						audioClip = process.generateAudio(task.getText(), task.getVoiceID().getPiperVoiceID());
						triggerOnPiperProcessDone(process);
					} catch (IOException | InterruptedException e) {
						// PiperProcess exited unexpectedly, remove the process
						log.error("{} had an unexpected exited, either crashed or terminated by user.", process);
						triggerOnPiperProcessCrash(process);

						process.stop();
						iter.remove();
						continue;
					}
					if (audioClip != null && audioClip.length > 0) {
						// Drop stale audio whose generation has been bumped (e.g. user
						// skipped past this dialog line while its synth was in flight).
						if (task.generation >= 0 && task.generation != currentGeneration.applyAsInt(task.audioQueueName)) {
							log.trace("Dropping stale audio for {} (gen {} != current {})",
								task.audioQueueName, task.generation, currentGeneration.applyAsInt(task.audioQueueName));
							break;
						}
						AudioQueue audioQueue =
							namedAudioQueueMap.computeIfAbsent(task.audioQueueName, audioQueueName -> new AudioQueue());
						audioQueue.queue.add(new AudioQueue.AudioTask(audioClip, task.getVolume(), task.isNarration()));

						signalAudioQueued();

						break;
					}
				}
			}

			unfinishedTasks.remove(task);
		}
	}

	public void processAudioQueue() {
		while (!processAudioQueueThread.isInterrupted()) {

			synchronized (namedAudioQueueMap) {
				try {
					while (!audioQueued) {
						namedAudioQueueMap.wait();
					}
					audioQueued = false;
				} catch (InterruptedException e) {
					return;
				}
			}

			namedAudioQueueMap.forEach((queueName, audioQueue) -> {

				if (!audioQueue.isPlaying() && !audioQueue.queue.isEmpty()) {
					audioQueue.setPlaying(true);

					// start a thread for each named audio queue
					new Thread(() -> {
						try {
							AudioQueue.AudioTask task;
							do {
								try (PlaybackGate.Hold ignored = playbackGate.acquire(queueName)) {
									task = audioQueue.queue.poll();
									if (task != null) {
										audioPlayer.playClip(task.getAudioClip(), task.getVolume(), queueName, task.isNarration());
									}
								}
							} while (task != null);
						} finally {
							audioQueue.setPlaying(false);
							if (!audioQueue.queue.isEmpty()) signalAudioQueued();
						}
					}, String.format("[%s] AudioPlayer Thread for %s", this, queueName)).start();
				}

			});
		}
	}

	private void signalAudioQueued() {
		synchronized (namedAudioQueueMap) {
			audioQueued = true;
			namedAudioQueueMap.notify();
		}
	}

	public void speak(String text, VoiceID voiceID, float volume, String audioQueueName) throws IOException {
		speak(text, voiceID, volume, audioQueueName, -1, false);
	}

	public void speak(String text, VoiceID voiceID, float volume, String audioQueueName, int generation, boolean narration) throws IOException {
		if (countAlive() == 0) {
			throw new IOException("No active PiperProcess instances running for " + voiceID.getModelName());
		}

		if (piperTaskQueue.size() > 10) {
			log.info("Cleared queue because queue size is too large. (more then 10)");
			clearQueue();
		}

		PiperTask task = new PiperTask(text, voiceID, volume, audioQueueName, generation, narration);
		unfinishedTasks.add(task);
		piperTaskQueue.add(task);
	}

	public void clearQueue() {
		piperTaskQueue.clear();
		unfinishedTasks.clear();
		namedAudioQueueMap.values().forEach(audioQueue -> {
			audioQueue.queue.clear();
		});
	}

	public void silenceQueue(String queueName) {
		piperTaskQueue.removeIf(task -> queueName.equals(task.getAudioQueueName()));
		unfinishedTasks.removeIf(task -> queueName.equals(task.getAudioQueueName()));
		AudioQueue audioQueue = namedAudioQueueMap.get(queueName);
		if (audioQueue != null) {
			audioQueue.queue.clear();
		}
		audioPlayer.stopQueue(queueName);
	}

	public int pendingAudioCount() {
		int total = piperTaskQueue.size();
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

	public int countAlive() {
		int result = 0;
		for (PiperProcess process : processMap.values()) {
			if (process.isAlive()) result++;
		}
		return result;
	}

	public void stop() {
		audioPlayer.stop();

		for (PiperProcess instance : processMap.values()) {
			instance.stop();
		}
		processMap.clear();

		// clear task and audio queue on stop
		clearQueue();

		processAudioQueueThread.interrupt();
		processPiperTaskThread.interrupt();
	}

	/**
	 * @param listener This is not called on the client thread, please be careful.
	 */
	public void addPiperListener(PiperProcessLifetimeListener listener) {
		piperProcessLifetimeListeners.add(listener);
	}

	public void removePiperListener(PiperProcessLifetimeListener listener) {
		piperProcessLifetimeListeners.remove(listener);
	}

	private void triggerOnPiperProcessBusy(PiperProcess process) {
		for (PiperProcessLifetimeListener listener : piperProcessLifetimeListeners) {
			listener.onPiperProcessBusy(process);
		}
	}

	private void triggerOnPiperProcessCrash(PiperProcess process) {
		for (PiperProcessLifetimeListener listener : piperProcessLifetimeListeners) {
			listener.onPiperProcessCrash(process);
		}
	}

	private void triggerOnPiperProcessDone(PiperProcess process) {
		for (PiperProcessLifetimeListener listener : piperProcessLifetimeListeners) {
			listener.onPiperProcessDone(process);
		}
	}

	private void triggerOnPiperProcessStart(PiperProcess process) {
		for (PiperProcessLifetimeListener listener : piperProcessLifetimeListeners) {
			listener.onPiperProcessStart(process);
		}
	}

	private void triggerOnPiperProcessExit(PiperProcess process) {
		for (PiperProcessLifetimeListener listener : piperProcessLifetimeListeners) {
			listener.onPiperProcessExit(process);
		}
	}

	@Override
	public String toString() {
		return String.format("Piper for %s with %d active processes", getModelLocal().getModelName(), countAlive());
	}

	// Renamed from TTSItem, decoupled from dependencies
	@Value
	@AllArgsConstructor
	private static class PiperTask {
		String text;
		VoiceID voiceID;
		float volume;
		String audioQueueName;
		int generation;
		boolean narration;
	}

	public interface PiperProcessLifetimeListener {
		default void onPiperProcessStart(PiperProcess process) {}

		default void onPiperProcessExit(PiperProcess process) {}

		// Busy generating voices
		default void onPiperProcessBusy(PiperProcess process) {}

		// Done generating voices
		default void onPiperProcessDone(PiperProcess process) {}

		default void onPiperProcessCrash(PiperProcess process) {}
	}
}
