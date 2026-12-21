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
        String outside = text;
        int start;
        while ((start = outside.indexOf(MOTION_QUERY)) >= 0) {
            int open = outside.indexOf('{', start);
            if (open < 0) {
                return outside.substring(0, start);
            }
            int depth = 0;
            int end = outside.length() - 1;
            for (int i = open; i < outside.length(); i++) {
                char c = outside.charAt(i);
                if (c == '{') {
                    depth++;
                } else if (c == '}' && --depth == 0) {
                    end = i;
                    break;
                }
            }
            outside = outside.substring(0, start) + outside.substring(end + 1);
        }
        return outside;
    }

    /**
     * Returns true when the text has an animation or keyframes outside the motion query.
     */
    static boolean hasAnimationOutsideMotionQuery(String text) {
        String outside = outsideMotionQuery(text);
        return outside.contains("animation") || outside.contains("@keyframes");
    }
}
