package io.github.mvclient.feature;

/** Frame times of the last frames, recorded once per rendered frame. */
public final class FrameStats {
	private FrameStats() {}
	public static final int SIZE = 240;
	private static final float[] MS = new float[SIZE];
	private static int head, count;
	private static long last;

	public static void frame() {
		long now = System.nanoTime();
		if (last != 0) {
			float ms = (now - last) / 1_000_000f;
			MS[head] = ms;
			head = (head + 1) % SIZE;
			if (count < SIZE) count++;
			Benchmark.frame(ms);
		}
		last = now;
	}

	public static int count() { return count; }

	/** i = 0 is the oldest frame kept. */
	public static float get(int i) {
		return MS[(head - count + i + SIZE * 2) % SIZE];
	}
}
