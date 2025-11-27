(ns antei.async
  "Async primitives for integration testing.

   These foundational functions handle waiting for conditions to be met,
   abstracting away timing concerns from higher-level query and assertion code.

   All functions return js/Promise that resolve when conditions are met or
   reject on timeout."
  (:require [reagent.core :as r]
            [re-frame.core :as rf]
            [applied-science.js-interop :as j]
            [antei.driver :as driver]))

;; =============================================================================
;; Core Async Utilities
;; =============================================================================

(defn wait-for-condition
  "Wait for a predicate function to return truthy value.

   Uses RTL's waitFor with automatic retries. The predicate must throw
   an error (or return falsy and we'll throw for it) to trigger retry.

   Fast-path optimization: If :fast-path? is true (default), checks condition
   immediately before entering retry loop. If already true, returns instantly.

   Args:
   - world: World map (contains :rtl)
   - pred-fn: Function that takes world and returns truthy when condition is met
   - opts: Optional map with :timeout (ms), :interval (ms), :description, :fast-path? (default true)

   Returns: js/Promise that resolves with the truthy value or rejects on timeout"
  ([world pred-fn]
   (wait-for-condition world pred-fn {}))
  ([world pred-fn {:keys [timeout interval description fast-path?]
                   :or {timeout 3000 interval 50 fast-path? true}}]
   (let [rtl (or (:rtl world)
                 (js/require "@testing-library/react"))
         wrapper-fn (fn []
                      (r/flush)  ; Ensure React has rendered latest state
                      (let [result (pred-fn world)]
                        (when-not result
                          (throw (js/Error. (str "Condition not met: " (or description "predicate")))))
                        result))]
     ;; Fast-path: check immediately if condition already true
     (if fast-path?
       (try
         (let [result (pred-fn world)]
           (if result
             ;; Condition already met, return immediately
             (js/Promise.resolve result)
             ;; Not met, fall through to retry loop
             (j/call rtl :waitFor wrapper-fn #js {:timeout timeout :interval interval})))
         (catch js/Error _
           ;; Predicate threw, fall through to retry loop
           (j/call rtl :waitFor wrapper-fn #js {:timeout timeout :interval interval})))
       ;; No fast-path, go straight to retry loop
       (j/call rtl :waitFor wrapper-fn #js {:timeout timeout :interval interval})))))

(defn wait-for-stable
  "Wait for React/re-frame to stabilize after state changes.

   Combines re-frame flush + React flush + small delay to ensure
   subscriptions propagate and components re-render.

   Args:
   - world: World map

   Returns: js/Promise that resolves with world after stabilization"
  [world]
  (js/Promise.
   (fn [resolve]
     ;; First flush: process any pending re-frame subscription updates
     (r/flush)
     ;; Small delay to allow subscription recalculations
     (js/setTimeout
      (fn []
        ;; Second flush: render components with fresh subscription values
        (r/flush)
        (resolve world))
      10))))

;; =============================================================================
;; Re-frame Async Utilities
;; =============================================================================

(defn wait-for-subscription
  "Wait for a re-frame subscription to match a condition.

   Args:
   - world: World map
   - subscription-vec: Re-frame subscription vector (e.g., [:modals/open? :map])
   - pred-fn: Predicate function that takes subscription value and returns truthy when met
   - opts: Optional map with :timeout, :interval, :description

   Returns: js/Promise that resolves with subscription value when condition is met"
  ([world subscription-vec pred-fn]
   (wait-for-subscription world subscription-vec pred-fn {}))
  ([world subscription-vec pred-fn opts]
   (wait-for-condition
    world
    (fn [_w]
      (let [value @(rf/subscribe subscription-vec)]
        (when (pred-fn value)
          value)))
    (merge {:description (str "subscription " subscription-vec)} opts))))

(defn wait-for-app-db
  "Wait for app-db path to have a specific value.

   Args:
   - world: World map
   - path: Vector path in app-db
   - expected-value: Expected value at path (or predicate function)
   - opts: Optional map with :timeout, :interval, :description

   Returns: js/Promise that resolves with actual value when condition is met"
  ([world path expected-value]
   (wait-for-app-db world path expected-value {}))
  ([world path expected-value opts]
   (let [pred-fn (if (fn? expected-value)
                   expected-value
                   (fn [v] (= v expected-value)))]
     (wait-for-condition
      world
      (fn [w]
        (let [db @(:app-db w)
              actual (get-in db path)]
          (when (pred-fn actual)
            actual)))
      (merge {:description (str "app-db path " path)} opts)))))

;; =============================================================================
;; DOM Async Utilities
;; =============================================================================

(defn wait-for-element
  "Wait for an element to appear in the DOM.

   Uses RTL's waitFor to repeatedly call a query function until it returns
   an element (non-nil result).

   Args:
   - world: World map
   - query-fn: Function that takes world and returns element or nil
   - opts: Optional map with :timeout, :interval, :description

   Returns: js/Promise that resolves with the found element"
  ([world query-fn]
   (wait-for-element world query-fn {}))
  ([world query-fn opts]
   (wait-for-condition
    world
    (fn [w]
      (let [element (query-fn w)]
        (when element
          element)))
    (merge {:description "element to appear"} opts))))

(defn wait-for-element-visible
  "Wait for an element to be present AND visible.

   An element is visible if it's in the DOM and not hidden via CSS
   (display: none or visibility: hidden).

   Args:
   - world: World map
   - query-fn: Function that takes world and returns element or nil
   - opts: Optional map with :timeout, :interval, :description

   Returns: js/Promise that resolves with the visible element"
  ([world query-fn]
   (wait-for-element-visible world query-fn {}))
  ([world query-fn opts]
   (wait-for-condition
    world
    (fn [w]
      (when-let [element (query-fn w)]
        (let [style (j/call js/window :getComputedStyle element)
              display (j/get style :display)
              visibility (j/get style :visibility)]
          (when-not (or (= display "none") (= visibility "hidden"))
            element))))
    (merge {:description "element to be visible"} opts))))

(defn wait-for-element-removed
  "Wait for an element to be removed from the DOM.

   Args:
   - world: World map
   - element: DOM element that should be removed
   - opts: Optional map with :timeout, :interval

   Returns: js/Promise that resolves when element is removed"
  ([world element]
   (wait-for-element-removed world element {}))
  ([world element {:keys [timeout interval] :or {timeout 3000 interval 50}}]
   (let [rtl (or (:rtl world)
                 (js/require "@testing-library/react"))]
     ;; RTL's waitForElementToBeRemoved expects the element to exist initially
     (if element
       (j/call rtl :waitForElementToBeRemoved
               (fn [] element)
               #js {:timeout timeout :interval interval})
       ;; If element doesn't exist, resolve immediately
       (js/Promise.resolve nil)))))

;; =============================================================================
;; Combination Utilities
;; =============================================================================

(defn wait-for-modal-open
  "Wait for a re-frame modal to be open.

   Combines app-db check with optional DOM element check.

   Args:
   - world: World map
   - modal-type: Modal keyword (e.g., :map)
   - opts: Optional map with :timeout, :check-dom? (default false)

   Returns: js/Promise that resolves when modal is open in app-db"
  ([world modal-type]
   (wait-for-modal-open world modal-type {}))
  ([world modal-type opts]
   (wait-for-app-db
    world
    [:modals modal-type]
    (fn [v] (some? v))
    (merge {:description (str "modal " modal-type " to open")} opts))))

(defn wait-for-count
  "Wait for a collection of elements to reach a specific count.

   Args:
   - world: World map
   - query-fn: Function that returns a NodeList or array
   - expected-count: Expected number of elements
   - opts: Optional map with :timeout, :interval

   Returns: js/Promise that resolves with the elements when count matches"
  ([world query-fn expected-count]
   (wait-for-count world query-fn expected-count {}))
  ([world query-fn expected-count opts]
   (wait-for-condition
    world
    (fn [w]
      (let [elements (query-fn w)
            count (j/get elements :length)]
        (when (= count expected-count)
          elements)))
    (merge {:description (str "element count to be " expected-count)} opts))))
