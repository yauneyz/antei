(ns antei.sync
  "Re-frame event and effect synchronization for async action tracking.

  This module provides tracking to ensure actions (like clicks) don't resolve
  until all cascading re-frame events AND effects have been processed.

  The key insight: DOM event handlers fire during user-event actions and dispatch
  re-frame events. Events may trigger effects (HTTP, setTimeout, etc.) which may
  dispatch more events. We track both events and effects to know when everything
  is truly complete."
  (:require [re-frame.core :as rf]))

(defn- promise? [v]
  (instance? js/Promise v))

(defn with-event-tracking
  "Wrap an action execution with re-frame event and effect tracking.

  Monitors all rf/dispatch calls and effect executions that occur during and
  after the action, and only resolves when all events and effects complete.

  Flow:
  1. Install dispatch wrapper that increments event counter
  2. Install effect wrapper that increments effect counter
  3. Install interceptor that decrements event counter after each event
  4. Execute the action (which triggers DOM handlers -> dispatches -> effects)
  5. Wait for both counters to reach 0 (all events and effects processed)
  6. Clean up tracking and resolve

  Args:
    action-fn - A function that returns a promise (e.g., the user.click call)

  Returns:
    Promise that resolves with action result after all events and effects complete"
  [action-fn]
  (js/Promise.
   (fn [resolve-outer]
     (let [pending-events (atom 0)
           pending-effects (atom 0)
           resolve-when-done (atom nil)
           original-dispatch rf/dispatch
           original-reg-fx rf/reg-fx
           wrapped-effects (atom {})

           ;; Check if everything is done
           all-done? (fn []
                      (and (zero? @pending-events)
                           (zero? @pending-effects)))

           ;; Trigger resolution if done
           maybe-resolve (fn []
                          (when (and (all-done?)
                                     @resolve-when-done)
                            (@resolve-when-done)))

           ;; Cleanup function
           cleanup! (fn []
                     (set! rf/dispatch original-dispatch)
                     (set! rf/reg-fx original-reg-fx)
                     (rf/clear-global-interceptor ::track-event-completion))

           ;; Interceptor to track event completion
           completion-interceptor
           (rf/->interceptor
            :id ::track-event-completion
            :after (fn [ctx]
                     ;; Decrement event counter after event processes
                     (swap! pending-events dec)
                     (maybe-resolve)
                     ctx))]

       ;; Install the event interceptor
       (rf/reg-global-interceptor completion-interceptor)

       ;; Replace dispatch to track new events
       (set! rf/dispatch
             (fn [event]
               (swap! pending-events inc)
               (original-dispatch event)))

       ;; Replace reg-fx to track effects
       (set! rf/reg-fx
             (fn [id handler]
               (let [;; Wrap the effect handler to track when it runs
                     wrapped-handler
                     (fn [value]
                       (swap! pending-effects inc)
                       (try
                         (let [result (handler value)]
                           ;; Check if effect returns a promise
                           (if (promise? result)
                             ;; Wait for promise to complete
                             (-> result
                                 (.then (fn [r]
                                         (swap! pending-effects dec)
                                         (maybe-resolve)
                                         r))
                                 (.catch (fn [e]
                                          (swap! pending-effects dec)
                                          (maybe-resolve)
                                          (throw e))))
                             ;; Synchronous effect, decrement immediately
                             (do
                               (swap! pending-effects dec)
                               (maybe-resolve)
                               result)))
                         (catch js/Error e
                           ;; Effect threw, still decrement
                           (swap! pending-effects dec)
                           (maybe-resolve)
                           (throw e))))]

                 ;; Store wrapped handler for this effect ID
                 (swap! wrapped-effects assoc id wrapped-handler)

                 ;; Register the wrapped handler with re-frame
                 (original-reg-fx id wrapped-handler))))

       ;; Execute the action
       (-> (action-fn)
           (.then (fn [result]
                    ;; Action complete, check if events/effects are done
                    (if (all-done?)
                      ;; Nothing pending, clean up and resolve
                      (do
                        (cleanup!)
                        (resolve-outer result))

                      ;; Events or effects still pending, wait for them
                      (reset! resolve-when-done
                              (fn []
                                ;; All complete, clean up
                                (cleanup!)
                                (resolve-outer result))))))
           (.catch (fn [error]
                     ;; Error during action, clean up and reject
                     (cleanup!)
                     (throw error))))))))
