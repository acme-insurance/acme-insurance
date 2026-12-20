package org.acme.console;

/**
 * Finds animation declarations that sit outside the no-preference motion query.
 */
final class MotionQueryCheck {

    static final String MOTION_QUERY = "@media (prefers-reduced-motion: no-preference)";

    private MotionQueryCheck() {
    }

    /**
     * Returns the text left after every motion query block is removed.
     */
    static String outsideMotionQuery(String text) {
        throw new UnsupportedOperationException();
    }

    /**
     * Returns true when the text has an animation or keyframes outside the motion query.
     */
    static boolean hasAnimationOutsideMotionQuery(String text) {
        throw new UnsupportedOperationException();
    }
}
