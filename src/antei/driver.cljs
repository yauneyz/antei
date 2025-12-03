(ns antei.driver
  "Core world creation and management for UI integration tests.

   The world map is the central data structure that threads through all test operations.
   It contains the DOM, RTL utilities, re-frame state, and logging for debugging."
  (:require [reagent.core :as r]
            [re-frame.core :as rf]
            [re-frame.db]
            [applied-science.js-interop :as j]
            [clojure.string :as str]
            [antei.rf-interceptor :as rf-log]
            ;; Ensure critical handlers/subscriptions exist for tests.
            ;; [app.events.modals]
            ;; [app.subs.aggregator :as subs-agg]
            ))

;; =============================================================================
;; JSDOM Setup
;; =============================================================================

(defn setup-jsdom!
  "Setup JSDOM environment for testing.
   This needs to run before any React code is loaded."
  []
  (when-not (exists? js/document)
    (let [JSDOM (.-JSDOM (js/require "jsdom"))
          html "<!DOCTYPE html><html><head><title>Test</title></head><body><div id=\"app\"></div></body></html>"
          dom (JSDOM. html #js {:url "http://localhost"
                                :pretendToBeVisual true
                                :resources "usable"})]
      ;; Set globals
      (set! js/window (.-window dom))
      (set! js/document (.-document (.-window dom)))
      (set! js/navigator (.-navigator (.-window dom)))
      (set! js/HTMLElement (.-HTMLElement (.-window dom)))
      (set! js/Element (.-Element (.-window dom)))
      (set! js/Event (.-Event (.-window dom)))
      (set! js/CustomEvent (.-CustomEvent (.-window dom)))
      (set! js/MouseEvent (.-MouseEvent (.-window dom)))
      (set! js/KeyboardEvent (.-KeyboardEvent (.-window dom)))

      ;; React still checks older IE APIs when wiring up the value change
      ;; polyfill, so provide harmless fallbacks to avoid runtime errors.
      (when-let [proto (.-prototype js/HTMLElement)]
        (when-not (.-attachEvent proto)
          (set! (.-attachEvent proto) (fn [_ _] nil)))
        (when-not (.-detachEvent proto)
          (set! (.-detachEvent proto) (fn [_ _] nil))))

      ;; Animation frame stubs
      (set! js/requestAnimationFrame (fn [callback] (js/setTimeout callback 16)))
      (set! js/cancelAnimationFrame (fn [id] (js/clearTimeout id))))))

;; Ensure re-frame logging/interceptors are installed once per test run.
(defonce ^:private env-initialized?
  (do
    (setup-jsdom!)
    (rf-log/install!)
    ;; (subs-agg/initialize)
    true))

;; =============================================================================
;; RTL Setup
;; =============================================================================

(defn get-rtl []
  (js/require "@testing-library/react"))

(defn get-user-event []
  (js/require "@testing-library/user-event"))

;; =============================================================================
;; World Creation
;; =============================================================================

(defn create-world
  "Create a world map for UI testing.

   Args:
   - root: Reagent component to render (e.g., Frame)
   - initial-db: Initial re-frame app-db state
   - opts: Optional map with :default-timeout (ms)

   Returns: World map with RTL utilities, re-frame state, and logging"
  ([root]
   (create-world root {} {}))
  ([root initial-db]
   (create-world root initial-db {}))
  ([root initial-db {:keys [default-timeout] :or {default-timeout 3000}}]
   (setup-jsdom!)

   ;; Clear and setup re-frame
   (rf/clear-subscription-cache!)
   (reset! re-frame.db/app-db (or initial-db {}))

   ;; Get RTL libraries
   (let [rtl (get-rtl)
         user-event-lib (get-user-event)
         ;; Get the default export which contains setup
         user-event (or (j/get user-event-lib :default) user-event-lib)

         ;; Create user event instance
         user (j/call user-event :setup)

         ;; Render component
         react-element (r/as-element [root])
         ;; RTL will use the document from the global scope set by setup-jsdom!
         rtl-result (j/call rtl :render react-element)

         ;; Extract RTL utilities
         container (j/get rtl-result :container)
         base-element (j/get rtl-result :baseElement)
         screen (j/get rtl :screen)
         within (j/get rtl :within)

         ;; Create pretty-dom function
         pretty-dom-fn (fn []
                        (when container
                          (try
                            (j/call rtl :prettyDOM container 10000)
                            (catch js/Error e
                              (str "Could not pretty print DOM: " (.-message e))))))

         ;; Create cleanup function
         cleanup-fn (fn []
                     (try
                       ;; Unmount component
                       (j/call rtl-result :unmount)
                       ;; Clear re-frame
                       (rf/clear-subscription-cache!)
                       ;; Cleanup RTL
                       (j/call rtl :cleanup)
                       (catch js/Error e
                         (js/console.warn "Cleanup error:" (.-message e)))))]

     ;; Flush initial render
     (r/flush)

     {:root root
      :container container
      :base-element base-element
      :render rtl-result
      :queries rtl-result
      :rtl rtl
      :screen screen
      :within within
      :unmount (j/get rtl-result :unmount)
      :rerender (j/get rtl-result :rerender)
      :app-db re-frame.db/app-db  ;; Actual atom reference
      :log (atom [])
      :events (atom [])
      :cleanup cleanup-fn
      :pretty-dom pretty-dom-fn
      :user user
      :default-timeout default-timeout})))

;; =============================================================================
;; World Utilities
;; =============================================================================

(defn log-step!
  "Add a step to the world's log.

   Returns: Updated world"
  [world step-description]
  (swap! (:log world) conj step-description)
  world)

(defn get-log
  "Get the full log from the world."
  [world]
  @(:log world))

(defn get-events
  "Get all captured events from the world."
  [world]
  @(:events world))

(defn cleanup-world!
  "Clean up a world after testing."
  [world]
  (when-let [cleanup-fn (:cleanup world)]
    (cleanup-fn))
  nil)

;; =============================================================================
;; Error Utilities
;; =============================================================================

(defn create-test-error
  "Create a detailed ex-info for test failures.

   Args:
   - world: Current world map
   - message: Error message
   - data: Additional error data

   Returns: ex-info with rich debugging context"
  [world message data]
  (ex-info message
           (merge data
                  {:log (get-log world)
                   :events (get-events world)
                   :dom (when-let [pretty-dom (:pretty-dom world)]
                          (pretty-dom))
                   :app-db-state (when (:app-db world)
                                   @(:app-db world))})))

(defn format-error
  "Format a test error with context for debugging.

   Returns: Formatted error string"
  [error]
  (let [data (ex-data error)
        message (ex-message error)]
    (str/join "\n"
              [(str "❌ " message)
               ""
               "📋 Test Log:"
               (str/join "\n" (map #(str "  " %) (:log data)))
               ""
               "🔥 Events Fired:"
               (str/join "\n" (map #(str "  " %) (:events data)))
               ""
               "🌳 DOM State:"
               (:dom data)
               ""
               "💾 App DB:"
               (pr-str (:app-db-state data))])))
