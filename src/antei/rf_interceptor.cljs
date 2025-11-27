(ns antei.rf-interceptor
  "Re-frame event logging interceptor for integration tests.

   Captures all dispatched events during tests for debugging and assertions."
  (:require [re-frame.core :as rf]))

;; =============================================================================
;; Event Logging Interceptor
;; =============================================================================

(def ^:private event-log (atom []))

(def log-events
  "Interceptor that logs all re-frame events during tests."
  (rf/->interceptor
   :id :integration/log-events
   :before (fn [context]
             (let [event (rf/get-coeffect context :event)]
               (swap! event-log conj event))
             context)))

;; =============================================================================
;; Public API
;; =============================================================================

(defn install!
  "Install the event logging interceptor.

   Call this once in test setup to start logging all events."
  []
  (rf/reg-global-interceptor log-events))

(defn clear-log!
  "Clear the event log.

   Call this before each test to start with a fresh log."
  []
  (reset! event-log []))

(defn get-log
  "Get the current event log.

   Returns: Vector of all dispatched events"
  []
  @event-log)

(defn get-events-by-id
  "Get all events with a specific event ID.

   Args:
   - event-id: Event keyword to filter by

   Returns: Vector of matching events"
  [event-id]
  (filter #(= (first %) event-id) @event-log))

(defn event-dispatched?
  "Check if a specific event was dispatched.

   Args:
   - event-id: Event keyword to check
   - pred: Optional predicate function to check event args

   Returns: Boolean"
  ([event-id]
   (some #(= (first %) event-id) @event-log))
  ([event-id pred]
   (some #(and (= (first %) event-id)
               (pred %))
         @event-log)))

(defn last-event
  "Get the last dispatched event.

   Returns: Event vector or nil"
  []
  (last @event-log))

(defn event-count
  "Get the total number of events dispatched.

   Returns: Integer count"
  []
  (count @event-log))

(defn events-match-sequence?
  "Check if events were dispatched in a specific sequence.

   Args:
   - event-ids: Sequence of event IDs to match

   Returns: Boolean"
  [event-ids]
  (let [actual-ids (mapv first @event-log)]
    (= (vec event-ids) actual-ids)))

;; =============================================================================
;; World Integration
;; =============================================================================

(defn attach-to-world!
  "Attach event log to world map.

   This allows the world to access the event log for debugging.

   Args:
   - world: World map

   Returns: Updated world with :events atom"
  [world]
  (assoc world :events event-log))
