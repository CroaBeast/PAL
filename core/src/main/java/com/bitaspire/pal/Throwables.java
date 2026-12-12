package com.bitaspire.pal;

import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@UtilityClass
class Throwables {

    /**
     * The message of the deepest cause.
     *
     * <p>What reaches a service is usually a wrapper: a {@code CompletionException} around
     * a {@code SQLException} around the driver's own. Only the innermost one says what
     * actually went wrong, which is what belongs in a log line.
     */
    @Nullable
    String rootMessage(@NotNull Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) current = current.getCause();
        return current.getMessage();
    }

    /**
     * As {@link #rootMessage}, but never null: an exception thrown with no message falls
     * back to its type. For text that reaches a user rather than a log line.
     */
    @NotNull
    String describe(@NotNull Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) current = current.getCause();

        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message;
    }
}
