package com.jordi.tvcbench;

import java.util.Arrays;

/**
 * Records every frame while armed. Called from the render thread only (mixin), except the
 * server tick hooks, which run on the integrated server thread and are synchronized.
 */
public final class FrameRecorder {
	private FrameRecorder() {}

	private static boolean armed;
	private static long lastFrameStart;
	private static long tickStart;
	private static long tickNanosThisFrame;

	// per frame
	private static float[] frameMs = new float[200_000];
	private static float[] tickMs = new float[200_000];
	private static long[] frameEndNanos = new long[200_000];
	private static int frames;

	// integrated server ticks during the window
	private static final Object SERVER_LOCK = new Object();
	private static long serverTickStart;
	private static float[] serverTickMs = new float[4096];
	private static int serverTicks;
	private static long armedAt;

	public static void arm() {
		frames = 0;
		tickNanosThisFrame = 0;
		lastFrameStart = 0;
		synchronized (SERVER_LOCK) {
			serverTicks = 0;
		}
		armedAt = System.nanoTime();
		armed = true;
	}

	public static void disarm() {
		armed = false;
	}

	public static boolean isArmed() {
		return armed;
	}

	public static long armedAt() {
		return armedAt;
	}

	public static void onFrameStart() {
		long now = System.nanoTime();
		if (armed) {
			if (lastFrameStart != 0) {
				if (frames == frameMs.length) {
					int n = frames * 2;
					frameMs = Arrays.copyOf(frameMs, n);
					tickMs = Arrays.copyOf(tickMs, n);
					frameEndNanos = Arrays.copyOf(frameEndNanos, n);
				}
				frameMs[frames] = (now - lastFrameStart) / 1_000_000f;
				tickMs[frames] = tickNanosThisFrame / 1_000_000f;
				frameEndNanos[frames] = now;
				frames++;
			}
			lastFrameStart = now;
		}
		tickNanosThisFrame = 0;
	}

	public static void onClientTickStart() {
		tickStart = System.nanoTime();
	}

	public static void onClientTickEnd() {
		if (tickStart != 0) {
			tickNanosThisFrame += System.nanoTime() - tickStart;
		}
	}

	public static void onServerTickStart() {
		serverTickStart = System.nanoTime();
	}

	public static void onServerTickEnd() {
		if (!armed || serverTickStart == 0) {
			return;
		}
		float ms = (System.nanoTime() - serverTickStart) / 1_000_000f;
		synchronized (SERVER_LOCK) {
			if (serverTicks == serverTickMs.length) {
				serverTickMs = Arrays.copyOf(serverTickMs, serverTicks * 2);
			}
			serverTickMs[serverTicks++] = ms;
		}
	}

	// entities rendered: per-second average, read and reset by the sampler
	private static long renderedSum;
	private static int renderedFrames;

	public static void onEntitiesRendered(int n) {
		renderedSum += n;
		renderedFrames++;
	}

	/** Average entities rendered per frame since the last call (-1 if no frame was drawn). */
	public static int takeRenderedAverage() {
		int avg = renderedFrames == 0 ? -1 : (int) Math.round((double) renderedSum / renderedFrames);
		renderedSum = 0;
		renderedFrames = 0;
		return avg;
	}

	public static int frames() {
		return frames;
	}

	public static float frameMs(int i) {
		return frameMs[i];
	}

	public static float tickMs(int i) {
		return tickMs[i];
	}

	public static long frameEndNanos(int i) {
		return frameEndNanos[i];
	}

	public static float[] serverTicksCopy() {
		synchronized (SERVER_LOCK) {
			return Arrays.copyOf(serverTickMs, serverTicks);
		}
	}

	/** Server ticks recorded so far (for the per-second log); copy of the tail from index from. */
	public static float[] serverTicksSince(int from) {
		synchronized (SERVER_LOCK) {
			if (from >= serverTicks) {
				return new float[0];
			}
			return Arrays.copyOfRange(serverTickMs, from, serverTicks);
		}
	}

	public static int serverTickCount() {
		synchronized (SERVER_LOCK) {
			return serverTicks;
		}
	}
}
