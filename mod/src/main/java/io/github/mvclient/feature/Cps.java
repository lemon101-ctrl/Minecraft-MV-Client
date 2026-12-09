package io.github.mvclient.feature;

import java.util.ArrayDeque;

/** Clicks per second, counted from real mouse presses (left and right). */
public final class Cps {
	private Cps() {}
	private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
	private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();

	public static void click(int button) {
		long now = System.currentTimeMillis();
		if (button == 0) LEFT.addLast(now);
		else if (button == 1) RIGHT.addLast(now);
	}

	private static int count(ArrayDeque<Long> q) {
		long cut = System.currentTimeMillis() - 1000;
		while (!q.isEmpty() && q.peekFirst() < cut) q.pollFirst();
		return q.size();
	}

	public static int left() { return count(LEFT); }
	public static int right() { return count(RIGHT); }
}
