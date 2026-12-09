package com.navercorp.pinpoint.bootstrap.util;

import com.navercorp.pinpoint.bootstrap.context.AsyncContext;
import com.navercorp.pinpoint.bootstrap.context.Trace;
import com.navercorp.pinpoint.bootstrap.context.scope.TraceScope;

public final class ScopeUtils {

    public static final String ASYNC_TRACE_SCOPE = AsyncContext.ASYNC_TRACE_SCOPE;

    /**
     * Entered by a client plugin that records the destination itself, e.g. a database client that sends its requests over HTTP.
     * An HTTP client plugin called inside this scope keeps its event, but must not record it as a link of the server map.
     * <p>
     * The scope has no destination, every HTTP call made inside it on the same thread is kept out of the server map.
     * A plugin that enters the scope must keep these conditions:
     * <ul>
     * <li>The scope is entered only inside an event that records the destination.</li>
     * <li>The scope is entered and left in before() and after() of the same interceptor.</li>
     * <li>No HTTP call to another destination is made inside the scope.</li>
     * </ul>
     */
    public static final String CLIENT_DESTINATION_TRACE_SCOPE = "##CLIENT_DESTINATION_TRACE_SCOPE";

    private ScopeUtils() {
    }

    public static void entryAsyncTraceScope(final Trace trace) {
        entryScope(trace, ASYNC_TRACE_SCOPE);
    }

    public static void entryScope(final Trace trace, final String scopeName) {
        final TraceScope scope = trace.getScope(scopeName);
        if (scope != null) {
            scope.tryEnter();
        }
    }

    public static void entryClientDestinationScope(final Trace trace) {
        TraceScope scope = trace.getScope(CLIENT_DESTINATION_TRACE_SCOPE);
        if (scope == null) {
            trace.addScope(CLIENT_DESTINATION_TRACE_SCOPE);
            scope = trace.getScope(CLIENT_DESTINATION_TRACE_SCOPE);
        }
        if (scope != null) {
            scope.tryEnter();
        }
    }

    public static boolean leaveClientDestinationScope(final Trace trace) {
        return leaveScope(trace, CLIENT_DESTINATION_TRACE_SCOPE);
    }

    public static boolean isClientDestinationScope(final Trace trace) {
        final TraceScope scope = trace.getScope(CLIENT_DESTINATION_TRACE_SCOPE);
        return scope != null && scope.isActive();
    }

    public static boolean leaveAsyncTraceScope(final Trace trace) {
        return leaveScope(trace, ASYNC_TRACE_SCOPE);
    }

    public static boolean leaveScope(final Trace trace, final String scopeName) {
        final TraceScope scope = trace.getScope(scopeName);
        if (scope != null) {
            if (scope.canLeave()) {
                scope.leave();
            } else {
                return false;
            }
        }
        return true;
    }

    public static boolean isAsyncTraceEndScope(final Trace trace) {
        return isAsyncTraceEndScope(trace, ASYNC_TRACE_SCOPE);
    }

    public static boolean isAsyncTraceEndScope(final Trace trace, final String scopeName) {
        if (!trace.isAsync()) {
            return false;
        }
        return isEndScope(trace, scopeName);
    }

    public static boolean isEndScope(final Trace trace, final String scopeName) {
        final TraceScope scope = trace.getScope(scopeName);
        return scope != null && !scope.isActive();
    }

    public static boolean hasScope(final Trace trace, final String scopeName) {
        final TraceScope scope = trace.getScope(scopeName);
        return scope != null;
    }

    public static boolean addScope(Trace trace, String scopeName) {
        // add async scope.
        final TraceScope oldScope = trace.addScope(scopeName);
        if (oldScope != null) {
            // delete corrupted trace.
//            deleteAsyncTrace(trace);
            return false;
        }
        return true;
    }
}
