package fun.qu_an.minecraft.asyncparticles.client.util.concurrent;

import it.unimi.dsi.fastutil.longs.AbstractLongSortedSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongBidirectionalIterator;
import it.unimi.dsi.fastutil.longs.LongComparator;
import it.unimi.dsi.fastutil.longs.LongComparators;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongIterators;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import it.unimi.dsi.fastutil.longs.LongSpliterator;
import it.unimi.dsi.fastutil.longs.LongSpliterators;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.AbstractSet;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.SortedSet;
import java.util.Spliterator;
import java.util.function.BooleanSupplier;

/**
 * Sorted in natural order based on the {@code long} symbol, it supports write-only operations and weakly consistent reads.
 * All modifications (including those made via views and iterators) are performed by the writing thread.
 * When transferring write permissions, a happens-before relationship must be established externally.
 * Each iterator is limited to use by a single thread and may still hold deleted entries. Once the write thread stops modifying the data,
 * newly initiated reads and traversals will see the accurate content.
 *
 * <p> A compressed binary prefix tree provides an index for an ordered bidirectional linked list of leaf nodes.
 * Traversing each path downward, the positions of the branch bits strictly decrease; paths that have left the tree also satisfy this condition.
 * Read threads do not need to retry, assist write threads, or wait for tree rotations. Keys and split points are immutable;
 */
public final class SingleWriterLongSortedSet extends AbstractLongSortedSet {
	private static final int SPLITERATOR_CHARACTERISTICS = Spliterator.DISTINCT | Spliterator.ORDERED | Spliterator.SORTED
		| Spliterator.NONNULL | Spliterator.CONCURRENT;
	private static final VarHandle TREE, FIRST, LAST, COUNT, LEFT, RIGHT, PREVIOUS, NEXT;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			TREE = lookup.findVarHandle(SingleWriterLongSortedSet.class, "tree", Node.class);
			FIRST = lookup.findVarHandle(SingleWriterLongSortedSet.class, "first", Leaf.class);
			LAST = lookup.findVarHandle(SingleWriterLongSortedSet.class, "last", Leaf.class);
			COUNT = lookup.findVarHandle(SingleWriterLongSortedSet.class, "count", int.class);
			LEFT = lookup.findVarHandle(Branch.class, "left", Node.class);
			RIGHT = lookup.findVarHandle(Branch.class, "right", Node.class);
			PREVIOUS = lookup.findVarHandle(Leaf.class, "previous", Leaf.class);
			NEXT = lookup.findVarHandle(Leaf.class, "next", Leaf.class);
		} catch (ReflectiveOperationException exception) {
			throw new ExceptionInInitializerError(exception);
		}
	}

	private final SingleWriterLongSortedSet root;
	private final BooleanSupplier isIteratorOwner;
	private final boolean hasLower;
	private final boolean hasUpper;
	private final long lower;
	private final long upper;

	// Only the root set uses these fields.
	private volatile Node tree;
	private volatile Leaf first;
	private volatile Leaf last;
	private volatile int count;

	public SingleWriterLongSortedSet() {
		this(ThreadUtil.currentThreadPredicate());
	}

	public SingleWriterLongSortedSet(BooleanSupplier isIteratorOwner) {
		root = this;
		this.isIteratorOwner = Objects.requireNonNull(isIteratorOwner);
		hasLower = hasUpper = false;
		lower = upper = 0;
	}

	private SingleWriterLongSortedSet(SingleWriterLongSortedSet root,
		boolean hasLower, long lower, boolean hasUpper, long upper) {
		if (hasLower && hasUpper && lower > upper) {
			throw new IllegalArgumentException("Reversed range");
		}
		this.root = root;
		this.isIteratorOwner = root.isIteratorOwner;
		this.hasLower = hasLower;
		this.lower = lower;
		this.hasUpper = hasUpper;
		this.upper = upper;
	}

	private boolean inRange(long key) {
		return (!hasLower || key >= lower) && (!hasUpper || key < upper);
	}

	@Override
	public boolean contains(long key) {
		if (!inRange(key)) {
			return false;
		}
		Node node = root.tree;
		while (node instanceof Branch branch) {
			node = key < branch.split ? branch.left : branch.right;
		}
		return node != null && ((Leaf) node).key == key;
	}

	@Override
	public boolean add(long key) {
		if (!inRange(key)) {
			throw new IllegalArgumentException("Key outside range: " + key);
		}
		return root.insert(key);
	}

	private boolean insert(long key) {
		Node node = tree;
		if (node == null) {
			Leaf leaf = new Leaf(key, null, null);
			TREE.setRelease(this, leaf);
			FIRST.setRelease(this, leaf);
			LAST.setRelease(this, leaf);
			COUNT.setRelease(this, 1);
			return true;
		}
		Branch parent = null;
		while (node instanceof Branch branch) {
			// All keys in the subtree share the same prefix above the current branching bit.
			// If the new key differs at a higher bit, insert the new branch here.
			if (((key ^ branch.split) >>> 1 >>> branch.bit) != 0) {
				break;
			}
			parent = branch;
			node = key < branch.split ? branch.left : branch.right;
		}
		long reference = node instanceof Branch branch ? branch.split : ((Leaf) node).key;
		long different = key ^ reference;
		if (different == 0) {
			return false;
		}
		int bit = 63 - Long.numberOfLeadingZeros(different);

		long split = Math.max(key, reference) & (-1L << bit);
		boolean onLeft = key < split;
		Leaf before;
		Leaf after;
		if (onLeft) {
			after = extreme(node, true);
			before = after.previous;
		} else {
			before = extreme(node, false);
			after = before.next;
		}
		Leaf leaf = new Leaf(key, before, after);
		Branch replacement = new Branch(bit, split, onLeft ? leaf : node, onLeft ? node : leaf);
		replace(parent, key, replacement);
		if (before == null) {
			FIRST.setRelease(this, leaf);
		} else {
			NEXT.setRelease(before, leaf);
		}
		if (after == null) {
			LAST.setRelease(this, leaf);
		} else {
			PREVIOUS.setRelease(after, leaf);
		}
		COUNT.setRelease(this, count + 1);
		return true;
	}

	@Override
	public boolean remove(long key) {
		return inRange(key) && root.delete(key, null);
	}

	private boolean delete(long key, Leaf expected) {
		Branch grandparent = null;
		Branch parent = null;
		Node node = tree;
		while (node instanceof Branch branch) {
			grandparent = parent;
			parent = branch;
			node = key < branch.split ? branch.left : branch.right;
		}
		if (node == null) {
			return false;
		}
		Leaf leaf = (Leaf) node;
		if (leaf.key != key || (expected != null && leaf != expected)) {
			return false;
		}
		if (parent == null) {
			TREE.setRelease(this, (Node) null);
		} else {
			replace(grandparent, key, parent.left == leaf ? parent.right : parent.left);
		}
		Leaf before = leaf.previous;
		Leaf after = leaf.next;
		if (before == null) {
			FIRST.setRelease(this, after);
		} else {
			NEXT.setRelease(before, after);
		}
		if (after == null) {
			LAST.setRelease(this, before);
		} else {
			PREVIOUS.setRelease(after, before);
		}
		// An existing cursor may still visit this leaf. Keep the node and its links intact.
		COUNT.setRelease(this, count - 1);
		return true;
	}

	private void replace(Branch parent, long key, Node replacement) {
		if (parent == null) {
			TREE.setRelease(this, replacement);
		} else if (key < parent.split) LEFT.setRelease(parent, replacement);
		else {
			RIGHT.setRelease(parent, replacement);
		}
	}

	private static Leaf extreme(Node node, boolean minimum) {
		while (node instanceof Branch branch) {
			node = minimum ? branch.left : branch.right;
		}
		return (Leaf) node;
	}

	/** Finds the nearest key in the given direction without traversing the leaf list. */
	private Leaf seek(long key, boolean forwards, boolean inclusive) {
		Node node = root.tree;
		if (node == null) {
			return null;
		}
		Node alternative = null;
		while (node instanceof Branch branch) {
			if (key < branch.split) {
				if (forwards) {
					alternative = branch.right;
				}
				node = branch.left;
			} else {
				if (!forwards) {
					alternative = branch.left;
				}
				node = branch.right;
			}
		}
		Leaf leaf = (Leaf) node;
		if ((inclusive && leaf.key == key) || (forwards ? leaf.key > key : leaf.key < key)) {
			return leaf;
		}
		return extreme(alternative, forwards);
	}

	private Leaf bounded(Leaf leaf) {
		return leaf != null && inRange(leaf.key) ? leaf : null;
	}

	private Leaf firstLeaf() {
		if (hasLower && hasUpper && lower == upper) {
			return null;
		}
		return bounded(hasLower ? seek(lower, true, true) : root.first);
	}

	private Leaf lastLeaf() {
		if (hasLower && hasUpper && lower == upper) {
			return null;
		}
		return bounded(hasUpper ? seek(upper, false, false) : root.last);
	}

	@Override
	public int size() {
		if (root == this) {
			return count;
		}
		int size = 0;
		for (Leaf leaf = firstLeaf(); leaf != null && inRange(leaf.key); leaf = leaf.next) {
			size++;
		}
		return size;
	}

	@Override
	public boolean isEmpty() {
		return firstLeaf() == null;
	}

	@Override
	public void clear() {
		if (root == this) {
			TREE.setRelease(this, (Node) null);
			FIRST.setRelease(this, (Leaf) null);
			LAST.setRelease(this, (Leaf) null);
			COUNT.setRelease(this, 0);
		} else {
			for (Leaf leaf = firstLeaf(); leaf != null && inRange(leaf.key); leaf = leaf.next) {
				root.delete(leaf.key, leaf);
			}
		}
	}

	@Override
	public LongComparator comparator() {
		return null;
	}

	@Override
	public long firstLong() {
		Leaf leaf = firstLeaf();
		if (leaf == null) {
			throw new NoSuchElementException();
		}
		return leaf.key;
	}

	@Override
	public long lastLong() {
		Leaf leaf = lastLeaf();
		if (leaf == null) {
			throw new NoSuchElementException();
		}
		return leaf.key;
	}

	@Override
	public LongSortedSet headSet(long to) {
		return hasUpper && to >= upper ? this : new SingleWriterLongSortedSet(root, hasLower, lower, true, to);
	}

	@Override
	public LongSortedSet tailSet(long from) {
		return hasLower && from <= lower ? this : new SingleWriterLongSortedSet(root, true, from, hasUpper, upper);
	}

	@Override
	public LongSortedSet subSet(long from, long to) {
		if (hasLower && from < lower) {
			from = lower;
		}
		if (hasUpper && to > upper) {
			to = upper;
		}
		if (hasLower && hasUpper && from == lower && to == upper) {
			return this;
		}
		return new SingleWriterLongSortedSet(root, true, from, true, to);
	}

	@Override
	public LongBidirectionalIterator iterator() {
		return new SetIterator(null, firstLeaf());
	}

	@Override
	public LongSpliterator spliterator() {
		// A weakly consistent traversal may visit a different number of keys than size() reports, including in range views.
		return LongSpliterators.asSpliteratorFromSortedUnknownSize(iterator(), SPLITERATOR_CHARACTERISTICS, null);
	}

	@Override
	public LongBidirectionalIterator iterator(long from) {
		if (hasLower && from < lower) {
			return iterator();
		}
		if (hasUpper && from >= upper) {
			return new SetIterator(lastLeaf(), null);
		}
		return new SetIterator(bounded(seek(from, false, true)), bounded(seek(from, true, false)));
	}

	// The inherited array conversion methods can allocate from size() before a concurrent removal.
	// When converting to an array, collect the keys actually visited in a separate buffer.
	@Override
	public long[] toLongArray() {
		return LongIterators.unwrap(iterator());
	}

	@Override
	public long[] toArray(long[] array) {
		long[] actual = toLongArray();
		if (array == null || array.length < actual.length) {
			return actual;
		}
		System.arraycopy(actual, 0, array, 0, actual.length);
		return array;
	}

	@Override
	public Object[] toArray() {
		return new LongArrayList(iterator()).toArray();
	}

	@Override
	public <T> T[] toArray(T[] array) {
		return new LongArrayList(iterator()).toArray(array);
	}

	@Override
	public int hashCode() {
		int hash = 0;
		for (LongBidirectionalIterator iterator = iterator(); iterator.hasNext();) {
			hash += Long.hashCode(iterator.nextLong());
		}
		return hash;
	}

	@Override
	public String toString() {
		StringBuilder result = new StringBuilder("{");
		LongBidirectionalIterator iterator = iterator();
		while (iterator.hasNext()) {
			if (result.length() > 1) {
				result.append(", ");
			}
			result.append(iterator.nextLong());
		}
		return result.append('}').toString();
	}

	/*
	 * Preserve fastutil's method delegation.
	 */
	@Deprecated
	@Override
	public long[] toLongArray(long[] array) {
		return toArray(array);
	}

	@Deprecated
	@Override
	public boolean add(Long key) {
		return add(key.longValue());
	}

	@Deprecated
	@Override
	public boolean contains(Object key) {
		return key != null && contains(((Long) key).longValue());
	}

	@Deprecated
	@Override
	public boolean remove(Object key) {
		return key != null && rem(((Long) key).longValue());
	}

	@Deprecated
	@Override
	public boolean rem(long key) {
		return remove(key);
	}

	@Deprecated
	@Override
	public LongSortedSet subSet(Long from, Long to) {
		return subSet(from.longValue(), to.longValue());
	}

	@Deprecated
	@Override
	public LongSortedSet headSet(Long to) {
		return headSet(to.longValue());
	}

	@Deprecated
	@Override
	public LongSortedSet tailSet(Long from) {
		return tailSet(from.longValue());
	}

	@Deprecated
	@Override
	public Long first() {
		return firstLong();
	}

	@Deprecated
	@Override
	public Long last() {
		return lastLong();
	}

	@Override
	public LongIterator longIterator() {
		return iterator();
	}

	@Override
	public LongSpliterator longSpliterator() {
		return spliterator();
	}

	@Override
	public SortedSet<Long> reversed() {
		return new Reversed(null, null);
	}

	private final class Reversed extends AbstractSet<Long> implements SortedSet<Long> {
		// Descending bounds are (to, from] in ascending order.
		private final Long from;
		private final Long to;
		private final SingleWriterLongSortedSet ascending;

		private Reversed(Long from, Long to) {
			this.from = from;
			this.to = to;
			if (from == null && to == null) {
				ascending = SingleWriterLongSortedSet.this;
				return;
			}

			long lo = hasLower ? lower : Long.MIN_VALUE;
			long hi = hasUpper ? upper : Long.MAX_VALUE;
			boolean boundedAbove = hasUpper;
			if (from != null && from != Long.MAX_VALUE) {
				hi = Math.min(hi, from + 1);
				boundedAbove = true;
			}
			if (to != null) {
				if (to == Long.MAX_VALUE) {
					lo = Long.MAX_VALUE;
					boundedAbove = true;
				} else {
					lo = Math.max(lo, to + 1);
				}
			}
			ascending = new SingleWriterLongSortedSet(root, hasLower || to != null, Math.min(lo, hi), boundedAbove, hi);
		}

		private void checkEndpoint(long key, boolean inclusive) {
			if ((hasLower && key < lower) || (hasUpper && (inclusive ? key >= upper : key > upper))
				|| (from != null && key > from) || (to != null && (inclusive ? key <= to : key < to))) {
				throw new IllegalArgumentException("Key outside range: " + key);
			}
		}

		@Override
		public SortedSet<Long> subSet(Long from, Long to) {
			if (from < to) {
				throw new IllegalArgumentException("Reversed range");
			}
			checkEndpoint(from, true);
			checkEndpoint(to, false);
			return new Reversed(from, to);
		}

		@Override
		public SortedSet<Long> headSet(Long to) {
			checkEndpoint(to, false);
			return new Reversed(from, to);
		}

		@Override
		public SortedSet<Long> tailSet(Long from) {
			checkEndpoint(from, true);
			return new Reversed(from, to);
		}

		@Override
		public SortedSet<Long> reversed() {
			return ascending;
		}

		@Override
		public LongIterator iterator() {
			return new LongIterator() {
				private final SetIterator cursor = ascending.new SetIterator(ascending.lastLeaf(), null);

				@Override
				public boolean hasNext() {
					return cursor.hasPrevious();
				}

				@Override
				public long nextLong() {
					return cursor.previousLong();
				}

				@Override
				public void remove() {
					cursor.remove();
				}
			};
		}

		@Override
		public LongSpliterator spliterator() {
			return LongSpliterators.asSpliteratorFromSortedUnknownSize(iterator(), SPLITERATOR_CHARACTERISTICS, comparator());
		}

		@Override
		public LongComparator comparator() {
			return LongComparators.OPPOSITE_COMPARATOR;
		}

		@Override
		public Long first() {
			return ascending.lastLong();
		}

		@Override
		public Long last() {
			return ascending.firstLong();
		}

		@Override
		public int size() {
			return ascending.size();
		}

		@Override
		public boolean isEmpty() {
			return ascending.isEmpty();
		}

		@Override
		public boolean add(Long key) {
			return ascending.add(key.longValue());
		}

		@Override
		public boolean contains(Object key) {
			return ascending.contains(key);
		}

		@Override
		public boolean remove(Object key) {
			return ascending.remove(key);
		}

		@Override
		public void clear() {
			ascending.clear();
		}
	}

	private final class SetIterator implements LongBidirectionalIterator {
		private Leaf previous;
		private Leaf next;
		private Leaf current;

		private SetIterator(Leaf previous, Leaf next) {
			this.previous = previous;
			this.next = next;
		}

		@Override
		public boolean hasNext() {
			return next != null;
		}

		@Override
		public boolean hasPrevious() {
			return previous != null;
		}

		@Override
		public long nextLong() {
			if (next == null) {
				throw new NoSuchElementException();
			}
			current = next;
			previous = current;
			next = bounded(current.next);
			return current.key;
		}

		@Override
		public long previousLong() {
			if (previous == null) {
				throw new NoSuchElementException();
			}
			current = previous;
			next = current;
			previous = bounded(current.previous);
			return current.key;
		}

		@Override
		public void remove() {
			if (!isIteratorOwner.getAsBoolean()) {
				throw new IllegalStateException("Current thread may not remove through this iterator");
			}
			if (current == null) {
				throw new IllegalStateException();
			}
			root.delete(current.key, current);
			if (previous == current) {
				previous = bounded(current.previous);
			}
			if (next == current) {
				next = bounded(current.next);
			}
			current = null;
		}
	}

	private abstract static class Node {
	}

	private static final class Branch extends Node {
		private final int bit;
		private final long split;
		private volatile Node left;
		private volatile Node right;

		private Branch(int bit, long split, Node left, Node right) {
			this.bit = bit;
			this.split = split;
			// Initialize the fields with plain stores before publishing the new branch.
			LEFT.set(this, left);
			RIGHT.set(this, right);
		}
	}

	private static final class Leaf extends Node {
		private final long key;
		private volatile Leaf previous;
		private volatile Leaf next;

		private Leaf(long key, Leaf previous, Leaf next) {
			this.key = key;
			// Initialize the fields with plain stores before publishing the new leaf.
			PREVIOUS.set(this, previous);
			NEXT.set(this, next);
		}
	}
}
