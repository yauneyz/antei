(ns antei.sync
  "Re-frame event synchronization for async action tracking.

  This module provides event tracking to ensure actions (like clicks) don't
  resolve until all cascading re-frame events have been processed.

  The key insight: DOM event handlers (onClick, etc.) fire during user-event
  actions and dispatch re-frame events. We need to track these events and
  wait for them all to complete before moving to stabilization."
  (:require [re-frame.core :as rf]))

(defn with-event-tracking
  "Wrap an action execution with re-frame event tracking.

  Monitors all rf/dispatch calls that occur during and after the action,
  and only resolves when all events (including cascading events) complete.

  Flow:
  1. Install dispatch wrapper that increments counter
  2. Install interceptor that decrements counter after each event
  3. Execute the action (which triggers DOM handlers -> dispatches)
  4. Wait for counter to reach 0 (all events processed)
  5. Clean up tracking and resolve

  Args:
    action-fn - A function that returns a promise (e.g., the user.click call)

  Returns:
    Promise that resolves with action result after all events complete"
  [action-fn]
  (js/Promise.
   (fn [resolve-outer]
     (let [pending (atom 0)
           resolve-when-done (atom nil)
           original-dispatch rf/dispatch

           ;; Interceptor to track event completion
           completion-interceptor
           (rf/->interceptor
            :id ::track-event-completion
            :after (fn [ctx]
                     ;; Decrement counter after event processes
                     (let [new-count (swap! pending dec)]
                       ;; If we hit 0 and someone is waiting, resolve
                       (when (and (zero? new-count)
                                  @resolve-when-done)
                         (@resolve-when-done)))
                     ctx))]

       ;; Install the interceptor
       (rf/reg-global-interceptor completion-interceptor)

       ;; Replace dispatch to track new events
       (set! rf/dispatch
             (fn [event]
               (swap! pending inc)
               (original-dispatch event)))

       ;; Execute the action
       (-> (action-fn)
           (.then (fn [result]
                    ;; Action complete, check if events are done
                    (if (zero? @pending)
                      ;; No events fired (or all already complete), clean up and resolve
                      (do
                        (set! rf/dispatch original-dispatch)
                        (rf/clear-global-interceptor ::track-event-completion)
                        (resolve-outer result))

                      ;; Events still pending, wait for them
                      (reset! resolve-when-done
                              (fn []
                                ;; All events complete, clean up
                                (set! rf/dispatch original-dispatch)
                                (rf/clear-global-interceptor ::track-event-completion)
                                (resolve-outer result))))))
           (.catch (fn [error]
                     ;; Error during action, clean up and reject
                     (set! rf/dispatch original-dispatch)
                     (rf/clear-global-interceptor ::track-event-completion)
                     (throw error))))))))
