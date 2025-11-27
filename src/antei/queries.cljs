(ns antei.queries
  "Query functions for finding DOM elements in UI tests.

   All queries pull React Testing Library primitives directly from the
   world to avoid hidden globals and make it easy to manage multiple
   render roots.

   Query naming conventions:
   - by-* : Sync queries, throw if not found
   - query-by-* : Sync queries, return nil if not found
   - find-by-* : Async queries with built-in retry (RTL native)
   - wait-for-* : Async queries with re-frame-aware timing (custom)"
  (:require [applied-science.js-interop :as j]
            [antei.driver :as driver]
            [antei.async :as async]))

;; =============================================================================
;; Internal Helpers
;; =============================================================================

(defn- ensure-queries [world]
  (or (:queries world)
      (throw (driver/create-test-error
              world
              "World is missing RTL query functions"
              {:world-keys (keys world)}))))

(defn- ensure-rtl [world]
  (or (:rtl world)
      (js/require "@testing-library/react")))

(defn- call-query [world method & args]
  (let [queries (ensure-queries world)]
    (apply j/call queries method args)))

(defn- call-rtl [world method & args]
  (let [rtl (ensure-rtl world)]
    (apply j/call rtl method args)))

(defn- js-opts [m]
  (when (seq m)
    (let [obj (js-obj)]
      (doseq [[k v] m]
        (j/assoc! obj (name k) v))
      obj)))

;; =============================================================================
;; Screen Queries (Preferred)
;; =============================================================================

(defn query-by-role
  "Find element by role, returns nil if not found."
  ([world role]
   (query-by-role world role {}))
  ([world role opts]
   (let [role-str (name role)
         q-opts (js-opts opts)]
     (if q-opts
       (call-query world :queryByRole role-str q-opts)
       (call-query world :queryByRole role-str)))))

(defn query-by-text [world text]
  (call-query world :queryByText text))

(defn by-role
  "Find element by ARIA role (most accessible).

   Now async-aware with retry: Returns promise that resolves when element appears.
   Uses fast-path optimization - returns immediately if element already exists."
  ([world role]
   (by-role world role {}))
  ([world role opts]
   (let [role-str (name role)
         query-opts (select-keys opts [:name])
         async-opts (select-keys opts [:timeout])
         merged-opts (merge {:timeout 3000} async-opts)]
     (async/wait-for-element
      world
      (fn [w] (query-by-role w role query-opts))
      merged-opts))))

(defn by-text
  "Find element by text.

   Now async-aware with retry: Returns promise that resolves when element appears.
   Uses fast-path optimization - returns immediately if element already exists."
  ([world text]
   (by-text world text {}))
  ([world text opts]
   (let [merged-opts (merge {:timeout 3000} opts)]
     (async/wait-for-element
      world
      (fn [w] (query-by-text w text))
      merged-opts))))

(defn by-label [world label]
  (call-query world :getByLabelText label))

(defn query-by-label [world label]
  (call-query world :queryByLabelText label))

(defn by-placeholder [world placeholder]
  (call-query world :getByPlaceholderText placeholder))

(defn query-by-placeholder [world placeholder]
  (call-query world :queryByPlaceholderText placeholder))

(defn by-test-id [world test-id]
  (call-query world :getByTestId test-id))

(defn query-by-test-id [world test-id]
  (call-query world :queryByTestId test-id))

;; =============================================================================
;; Async Queries (Auto-retry)
;; =============================================================================

(defn find-by-role
  "Find element by role asynchronously, searching entire document (includes portals).
   Uses screen queries to search beyond the container for portalled elements.

   Automatically retries until element appears or timeout (default 3000ms).
   This handles subscription propagation and React re-renders automatically."
  ([world role]
   (find-by-role world role {}))
  ([world role opts]
   (let [role-str (name role)
         ;; Default timeout 3000ms for re-frame subscription lag
         q-opts (js-opts (merge {:timeout 3000} opts))
         screen (:screen world)]
     (j/call screen :findByRole role-str q-opts))))

(defn find-by-text
  "Find element by text asynchronously, searching entire document (includes portals).
   Uses screen queries to search beyond the container for portalled elements.

   Automatically retries until element appears or timeout (default 3000ms).
   This handles subscription propagation and React re-renders automatically."
  ([world text]
   (find-by-text world text {}))
  ([world text opts]
   (let [;; Default timeout 3000ms for re-frame subscription lag
         q-opts (js-opts (merge {:timeout 3000} opts))
         screen (:screen world)]
     (j/call screen :findByText text q-opts))))

;; =============================================================================
;; CSS Selector Queries (Fallback)
;; =============================================================================

(defn by-selector [world selector]
  (let [container (:container world)
        from-container (when container
                          (j/call container :querySelector selector))
        from-document (when (exists? js/document)
                        (j/call js/document :querySelector selector))]
    (or from-container from-document)))

(defn all-by-selector [world selector]
  (let [container (:container world)
        results (when container
                   (j/call container :querySelectorAll selector))]
    (cond
      (and results (> (j/get results :length) 0)) results
      (exists? js/document) (j/call js/document :querySelectorAll selector)
      :else results)))

(defn find-by-selector
  "Find element by CSS selector asynchronously with automatic retry.
   Searches both container and document (for portalled elements).

   Automatically retries until element appears or timeout (default 3000ms)."
  ([world selector]
   (find-by-selector world selector {}))
  ([world selector opts]
   (async/wait-for-element
    world
    (fn [w] (by-selector w selector))
    opts)))


;; =============================================================================
;; Compound Queries
;; =============================================================================

(defn button-by-text [world text]
  (by-role world :button {:name text}))

(defn query-button-by-text [world text]
  (query-by-role world :button {:name text}))

(defn dialog
  "Find dialog element.

   Now async-aware with retry: Returns promise that resolves when dialog appears.
   Uses fast-path optimization - returns immediately if dialog already exists."
  ([world]
   (dialog world {}))
  ([world opts]
   (by-role world :dialog opts)))

(defn query-dialog [world]
  (query-by-role world :dialog))

;; =============================================================================
;; Query Result Utilities
;; =============================================================================

(defn element-exists? [world query-fn & args]
  (try
    (some? (apply query-fn world args))
    (catch js/Error _
      false)))
