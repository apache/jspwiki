/*
    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.
 */
package org.apache.wiki.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluates {@link java.util.regex} matches with an upper bound on matching
 * time. The JDK regex engine backtracks, so a pathological pattern such as
 * {@code (a+)+$} matched against a long non-matching subject takes exponential
 * time and pins a CPU ("catastrophic backtracking" / ReDoS). When either the
 * pattern or the subject is user-controlled — as with wiki plugin parameters
 * matched against page content — every match must be time-boxed.
 * <p>
 * The subject is wrapped in a deadline-checking {@link CharSequence}: the
 * engine reads the subject on every matching step, so a runaway match is
 * aborted shortly after the deadline passes and reported as a non-match.
 *
 * @since 3.0.1
 */
public final class TimeLimitedRegex {

    private static final Logger LOG = LogManager.getLogger(TimeLimitedRegex.class);

    /**
     * Default time budget for a single match, in milliseconds. Value is
     * <tt>{@value}</tt>.
     */
    public static final long DEFAULT_TIMEOUT_MILLIS = 1_000L;

    /**
     * The deadline is re-checked every this many character accesses; must be a
     * power of two.
     */
    private static final int CHECK_MASK = 1_024 - 1;

    private TimeLimitedRegex() {
    }

    /**
     * Attempts to match the whole subject against the given pattern, giving up
     * after {@link #DEFAULT_TIMEOUT_MILLIS} milliseconds.
     *
     * @param subject the character sequence to match.
     * @param pattern the compiled pattern.
     * @return {@code true} if the whole subject matches; {@code false} if it
     * doesn't, or if the time budget was exceeded.
     */
    public static boolean matches(final CharSequence subject, final Pattern pattern) {
        return matches(subject, pattern, DEFAULT_TIMEOUT_MILLIS);
    }

    /**
     * Attempts to match the whole subject against the given pattern, giving up
     * after {@code timeoutMillis} milliseconds. A match that exceeds its budget
     * is logged as a warning and treated as a non-match.
     *
     * @param subject the character sequence to match.
     * @param pattern the compiled pattern.
     * @param timeoutMillis time budget for this match, in milliseconds.
     * @return {@code true} if the whole subject matches; {@code false} if it
     * doesn't, or if the time budget was exceeded.
     */
    public static boolean matches(final CharSequence subject, final Pattern pattern, final long timeoutMillis) {
        final Matcher matcher = pattern.matcher(new DeadlineCharSequence(subject, System.nanoTime() + timeoutMillis * 1_000_000L));
        try {
            return matcher.matches();
        } catch (final MatchTimeoutException e) {
            LOG.warn("Regular expression '{}' exceeded its {} ms matching budget on a {} character subject; treating as no match",
                    pattern.pattern(), timeoutMillis, subject.length());
            return false;
        }
    }

    /**
     * Matchers built by {@link #matcher(Pattern, CharSequence)}, keyed by identity, so that
     * {@link #find(Matcher)} can find the deadline to arm for the duration of a single
     * {@code find()} call. A matcher is removed once its scan is exhausted.
     */
    private static final Map< Matcher, Deadline > DEADLINES = Collections.synchronizedMap(new IdentityHashMap<>());

    /**
     * Builds a matcher for scanning a subject with repeated {@link #find(Matcher)}
     * calls, e.g. to replace every occurrence of a markup element in a page. The
     * deadline covers the whole scan, not a single {@code find()} call, so a
     * pattern that keeps matching small pieces of a huge subject still gets cut
     * off after {@link #DEFAULT_TIMEOUT_MILLIS}.
     *
     * @param pattern the compiled pattern.
     * @param subject the character sequence to scan.
     * @return a matcher to be driven with {@link #find(Matcher)}.
     */
    public static Matcher matcher(final Pattern pattern, final CharSequence subject) {
        return matcher(pattern, subject, DEFAULT_TIMEOUT_MILLIS);
    }

    /**
     * Same as {@link #matcher(Pattern, CharSequence)}, with an explicit time
     * budget for the whole scan.
     *
     * @param pattern the compiled pattern.
     * @param subject the character sequence to scan.
     * @param timeoutMillis time budget for the whole scan, in milliseconds.
     * @return a matcher to be driven with {@link #find(Matcher)}.
     */
    public static Matcher matcher(final Pattern pattern, final CharSequence subject, final long timeoutMillis) {
        final Deadline deadline = new Deadline(System.nanoTime() + timeoutMillis * 1_000_000L);
        deadline.armed = false; // find() arms it only for the duration of each call
        final Matcher matcher = pattern.matcher(new DeadlineCharSequence(subject, deadline));
        DEADLINES.put(matcher, deadline);
        return matcher;
    }

    /**
     * Advances a matcher built by {@link #matcher(Pattern, CharSequence)}, treating
     * a match that overruns the scan's time budget as "nothing left to find" rather
     * than letting the backtracking engine run unbounded. The deadline is only armed
     * for the duration of this call, so a subsequent {@code appendTail}/{@code
     * appendReplacement} on the same matcher is unaffected by an earlier timeout.
     *
     * @param matcher a matcher built by {@link #matcher(Pattern, CharSequence)}.
     * @return {@code true} if another match was found within budget.
     */
    public static boolean find(final Matcher matcher) {
        final Deadline deadline = DEADLINES.get(matcher);
        if (deadline == null) {
            return matcher.find();
        }
        deadline.armed = true;
        try {
            final boolean found = matcher.find();
            if (!found) {
                DEADLINES.remove(matcher);
            }
            return found;
        } catch (final MatchTimeoutException e) {
            LOG.warn("Regular expression '{}' exceeded its matching budget; treating the rest of the subject as unmatched",
                    matcher.pattern().pattern());
            DEADLINES.remove(matcher);
            return false;
        } finally {
            deadline.armed = false;
        }
    }

    /**
     * Thrown internally when the matching deadline has passed.
     */
    private static final class MatchTimeoutException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    /**
     * The nanoTime deadline for a scan, and whether the deadline is currently armed. The
     * deadline is only enforced while armed, so it never trips an unrelated call such as
     * {@code appendTail} that reads the same subject outside of {@code find()}.
     */
    private static final class Deadline {

        private final long m_deadlineNanos;
        private volatile boolean armed = true;

        Deadline(final long deadlineNanos) {
            m_deadlineNanos = deadlineNanos;
        }

        boolean expired() {
            return System.nanoTime() - m_deadlineNanos > 0;
        }
    }

    /**
     * View over a subject that aborts any regex match still reading it after
     * the deadline.
     */
    private static final class DeadlineCharSequence implements CharSequence {

        private final CharSequence m_subject;
        private final Deadline m_deadline;
        private int m_accesses;

        DeadlineCharSequence(final CharSequence subject, final long deadlineNanos) {
            this(subject, new Deadline(deadlineNanos));
        }

        DeadlineCharSequence(final CharSequence subject, final Deadline deadline) {
            m_subject = subject;
            m_deadline = deadline;
        }

        @Override
        public char charAt(final int index) {
            if (m_deadline.armed && (++m_accesses & CHECK_MASK) == 0 && m_deadline.expired()) {
                throw new MatchTimeoutException();
            }
            return m_subject.charAt(index);
        }

        @Override
        public int length() {
            return m_subject.length();
        }

        @Override
        public CharSequence subSequence(final int start, final int end) {
            return new DeadlineCharSequence(m_subject.subSequence(start, end), m_deadline);
        }

        @Override
        public String toString() {
            return m_subject.toString();
        }

    }
}