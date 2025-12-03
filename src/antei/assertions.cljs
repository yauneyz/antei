(ns antei.assertions
  "Assertion functions for UI integration tests.

   All assertions now use unified async API with retry and fast-path optimization.
   Each assertion calls cljs.test/is so they count as test assertions.

   All assertions:
   - Take world as first argument
   - Return world unchanged (for threading) or promise of world
   - Use cljs.test/is for assertion counting
   - Throw ex-info with rich context on failure
   - Log the assertion for debugging"
  (:require [cljs.test :refer-macros [is]]
            [applied-science.js-interop :as j]
            [antei.driver :as driver]
            [antei.queries :as q]
            [antei.async :as async]))

;; =============================================================================
;; Helpers
;; =============================================================================

(defn- get-text-content
  "Get text content from element, using value property for form inputs.

  For input, textarea, and select elements, typed text is stored in the value
  property, not textContent."
  [element]
  (let [tag-name (some-> element (j/get :tagName) (.toLowerCase))]
    (if (contains? #{"input" "textarea" "select"} tag-name)
      (j/get element :value)
      (j/get element :textContent))))

;; =============================================================================
;; Presence Assertions
;; =============================================================================

(defn present?
  "Assert that an element is present in the DOM.

   Now async-aware with retry: If element is nil, will retry using provided query-fn.
   If element is provided directly, checks immediately (backward compatible).

   Args:
   - world: World map
   - element-or-test-id-or-query-fn: DOM element, test-id string, or function that takes world and returns element
   - hint: Optional hint for error message

   Returns: js/Promise that resolves with world when element is present"
  ([world element-or-test-id-or-query-fn]
   (present? world element-or-test-id-or-query-fn nil))
  ([world element-or-test-id-or-query-fn hint]
   (driver/log-step! world (str "Assert present: " (or hint element-or-test-id-or-query-fn "element")))
   (cond
     ;; String test-id provided - convert to query function
     (string? element-or-test-id-or-query-fn)
     (present? world
               (fn [w] (q/query-by-test-id w element-or-test-id-or-query-fn))
               (or hint element-or-test-id-or-query-fn))

     ;; Query function provided - use async retry
     (fn? element-or-test-id-or-query-fn)
     (-> (async/wait-for-element world element-or-test-id-or-query-fn {:description (or hint "element")})
         (.then (fn [element]
                  (is element (str "Element should be present" (when hint (str ": " hint))))
                  world))
         (.catch (fn [e]
                   (throw (driver/create-test-error
                           world
                           (str "Element not found" (when hint (str ": " hint)))
                           {:query hint
                            :error (.-message e)})))))

     ;; Element provided directly - check immediately (fast path)
     :else
     (do
       (is element-or-test-id-or-query-fn (str "Element should be present" (when hint (str ": " hint))))
       (if element-or-test-id-or-query-fn
         (js/Promise.resolve world)
         (throw (driver/create-test-error
                 world
                 (str "Element not found" (when hint (str ": " hint)))
                 {:query hint})))))))

(defn absent?
  "Assert that an element is NOT present in the DOM.

   Args:
   - world: World map
   - element-or-test-id-or-query-fn: DOM element (should be nil), test-id string, or query function
   - hint: Optional hint for error message

   Returns: World (unchanged)"
  ([world element-or-test-id-or-query-fn]
   (absent? world element-or-test-id-or-query-fn nil))
  ([world element-or-test-id-or-query-fn hint]
   (driver/log-step! world (str "Assert absent: " (or hint element-or-test-id-or-query-fn "element")))
   (cond
     ;; String test-id provided - convert to query function
     (string? element-or-test-id-or-query-fn)
     (absent? world
              (fn [w] (q/query-by-test-id w element-or-test-id-or-query-fn))
              (or hint element-or-test-id-or-query-fn))

     ;; Query function provided - call it
     (fn? element-or-test-id-or-query-fn)
     (let [element (element-or-test-id-or-query-fn world)]
       (when element
         (throw (driver/create-test-error
                 world
                 (str "Element should not exist" (when hint (str ": " hint)))
                 {:query hint
                  :found element})))
       world)

     ;; Element provided directly
     :else
     (do
       (when element-or-test-id-or-query-fn
         (throw (driver/create-test-error
                 world
                 (str "Element should not exist" (when hint (str ": " hint)))
                 {:query hint
                  :found element-or-test-id-or-query-fn})))
       world))))


;; =============================================================================
;; Text Assertions
;; =============================================================================

(defn has-text?
  "Assert that an element contains specific text.

   Now async-aware with retry: If element-or-query-fn is a function, waits for element
   with text to appear. If element is provided directly, checks immediately.

   Args:
   - world: World map
   - element-or-test-id-or-query-fn: DOM element, test-id string, or function that takes world and returns element
   - expected-text: Text to check for
   - opts: Optional map with :timeout (default 3000ms)

   Returns: js/Promise that resolves with world when text is present"
  ([world element-or-test-id-or-query-fn expected-text]
   (has-text? world element-or-test-id-or-query-fn expected-text {}))
  ([world element-or-test-id-or-query-fn expected-text opts]
   (driver/log-step! world (str "Assert has text: \"" expected-text "\""))
   (cond
     ;; String test-id provided - convert to query function
     (string? element-or-test-id-or-query-fn)
     (has-text? world
                (fn [w] (q/query-by-test-id w element-or-test-id-or-query-fn))
                expected-text
                opts)

     ;; Query function provided - use async retry
     (fn? element-or-test-id-or-query-fn)
     (-> (async/wait-for-condition
          world
          (fn [w]
            (when-let [element (element-or-test-id-or-query-fn w)]
              (let [actual-text (get-text-content element)]
                (when (.includes actual-text expected-text)
                  element))))
          (merge {:description (str "element with text \"" expected-text "\"")} opts))
         (.then (fn [element]
                  (is element (str "Element should contain text: \"" expected-text "\""))
                  world))
         (.catch (fn [e]
                   (throw (driver/create-test-error
                           world
                           (str "Element does not contain text: \"" expected-text "\"")
                           {:expected expected-text
                            :error (.-message e)})))))

     ;; Element provided directly - check immediately
     :else
     (let [actual-text (get-text-content element-or-test-id-or-query-fn)
           has-text? (.includes actual-text expected-text)]
       (is has-text? (str "Element should contain text: \"" expected-text "\""))
       (if has-text?
         (js/Promise.resolve world)
         (throw (driver/create-test-error
                 world
                 (str "Element does not contain text: \"" expected-text "\"")
                 {:expected expected-text
                  :actual actual-text})))))))

(defn has-exact-text?
  "Assert that an element has exact text (trimmed).

   Args:
   - world: World map
   - element: DOM element
   - expected-text: Exact text to check for

   Returns: World (unchanged)"
  [world element expected-text]
  (driver/log-step! world (str "Assert exact text: \"" expected-text "\""))
  (let [actual-text (.trim (j/get element :textContent))]
    (when-not (= actual-text expected-text)
      (throw (driver/create-test-error
              world
              (str "Element text does not match exactly")
              {:expected expected-text
               :actual actual-text}))))
  world)


;; =============================================================================
;; Attribute Assertions
;; =============================================================================

(defn has-class?
  "Assert that an element has a specific CSS class.

   Args:
   - world: World map
   - element: DOM element
   - class-name: CSS class to check for

   Returns: World (unchanged)"
  [world element class-name]
  (driver/log-step! world (str "Assert has class: " class-name))
  (let [class-list (j/get element :classList)]
    (when-not (j/call class-list :contains class-name)
      (throw (driver/create-test-error
              world
              (str "Element does not have class: " class-name)
              {:expected class-name
               :actual (j/call class-list :toString)}))))
  world)

(defn has-attribute?
  "Assert that an element has a specific attribute.

   Args:
   - world: World map
   - element: DOM element
   - attr-name: Attribute name
   - expected-value: Optional expected value

   Returns: World (unchanged)"
  ([world element attr-name]
   (driver/log-step! world (str "Assert has attribute: " attr-name))
   (when-not (j/call element :hasAttribute attr-name)
     (throw (driver/create-test-error
             world
             (str "Element does not have attribute: " attr-name)
             {:expected-attribute attr-name})))
   world)
  ([world element attr-name expected-value]
   (driver/log-step! world (str "Assert attribute " attr-name " = " expected-value))
   (let [actual-value (j/call element :getAttribute attr-name)]
     (when-not (= actual-value expected-value)
       (throw (driver/create-test-error
               world
               (str "Attribute value mismatch: " attr-name)
               {:expected expected-value
                :actual actual-value}))))
   world))

;; =============================================================================
;; Count Assertions
;; =============================================================================

(defn count=
  "Assert that a collection/query has a specific count.

   Args:
   - world: World map
   - elements: NodeList or array of elements
   - expected-count: Expected number of elements

   Returns: World (unchanged)"
  [world elements expected-count]
  (driver/log-step! world (str "Assert count = " expected-count))
  (let [actual-count (j/get elements :length)]
    (when-not (= actual-count expected-count)
      (throw (driver/create-test-error
              world
              (str "Element count mismatch")
              {:expected expected-count
               :actual actual-count}))))
  world)

(defn count>
  "Assert that a collection has more than N elements.

   Args:
   - world: World map
   - elements: NodeList or array of elements
   - min-count: Minimum count

   Returns: World (unchanged)"
  [world elements min-count]
  (driver/log-step! world (str "Assert count > " min-count))
  (let [actual-count (j/get elements :length)]
    (when-not (> actual-count min-count)
      (throw (driver/create-test-error
              world
              (str "Element count not greater than " min-count)
              {:min-expected min-count
               :actual actual-count}))))
  world)

;; =============================================================================
;; State Assertions
;; =============================================================================

(defn checked?
  "Assert that a checkbox/radio is checked.

   Args:
   - world: World map
   - element-or-test-id: DOM checkbox/radio element or test-id string

   Returns: World (unchanged) or js/Promise of world"
  [world element-or-test-id]
  (driver/log-step! world "Assert checked")
  (if (string? element-or-test-id)
    ;; String test-id provided - resolve to element first
    (-> (q/by-test-id world element-or-test-id)
        (.then (fn [element]
                 (when-not (j/get element :checked)
                   (throw (driver/create-test-error
                           world
                           "Element is not checked"
                           {:checked false})))
                 world)))
    ;; Element provided directly
    (do
      (when-not (j/get element-or-test-id :checked)
        (throw (driver/create-test-error
                world
                "Element is not checked"
                {:checked false})))
      (js/Promise.resolve world))))

(defn unchecked?
  "Assert that a checkbox/radio is NOT checked.

   Args:
   - world: World map
   - element-or-test-id: DOM checkbox/radio element or test-id string

   Returns: World (unchanged) or js/Promise of world"
  [world element-or-test-id]
  (driver/log-step! world "Assert unchecked")
  (if (string? element-or-test-id)
    ;; String test-id provided - resolve to element first
    (-> (q/by-test-id world element-or-test-id)
        (.then (fn [element]
                 (when (j/get element :checked)
                   (throw (driver/create-test-error
                           world
                           "Element is checked (expected unchecked)"
                           {:checked true})))
                 world)))
    ;; Element provided directly
    (do
      (when (j/get element-or-test-id :checked)
        (throw (driver/create-test-error
                world
                "Element is checked (expected unchecked)"
                {:checked true})))
      (js/Promise.resolve world))))

(defn disabled?
  "Assert that an element is disabled.

   Args:
   - world: World map
   - element: DOM element

   Returns: World (unchanged)"
  [world element]
  (driver/log-step! world "Assert disabled")
  (when-not (j/get element :disabled)
    (throw (driver/create-test-error
            world
            "Element is not disabled"
            {:disabled false})))
  world)

(defn enabled?
  "Assert that an element is enabled (not disabled).

   Args:
   - world: World map
   - element: DOM element

   Returns: World (unchanged)"
  [world element]
  (driver/log-step! world "Assert enabled")
  (when (j/get element :disabled)
    (throw (driver/create-test-error
            world
            "Element is disabled (expected enabled)"
            {:disabled true})))
  world)

(defn visible?
  "Assert that an element is visible.

   Args:
   - world: World map
   - element: DOM element

   Returns: World (unchanged)"
  [world element]
  (driver/log-step! world "Assert visible")
  (when element
    (let [style (j/call js/window :getComputedStyle element)
          display (j/get style :display)
          visibility (j/get style :visibility)]
      (when (or (= display "none") (= visibility "hidden"))
        (throw (driver/create-test-error
                world
                "Element is not visible"
                {:display display
                 :visibility visibility})))))
  world)

;; =============================================================================
;; Re-frame State Assertions
;; =============================================================================

(defn app-db-has?
  "Assert that app-db contains a specific path/value.

   Args:
   - world: World map
   - path: Vector path in app-db
   - expected-value: Expected value at path (optional)

   Returns: World (unchanged)"
  ([world path]
   (driver/log-step! world (str "Assert app-db has path: " path))
   (let [db @(:app-db world)
         actual-value (get-in db path ::not-found)]
     (when (= actual-value ::not-found)
       (throw (driver/create-test-error
               world
               (str "app-db does not have path: " path)
               {:path path
                :app-db db}))))
   world)
  ([world path expected-value]
   (driver/log-step! world (str "Assert app-db " path " = " expected-value))
   (let [db @(:app-db world)
         actual-value (get-in db path)]
     (when-not (= actual-value expected-value)
       (throw (driver/create-test-error
               world
               (str "app-db value mismatch at path: " path)
               {:path path
                :expected expected-value
                :actual actual-value}))))
   world))

;; =============================================================================
;; Modal-Specific Assertions
;; =============================================================================

(defn modal-open?
  "Assert that a modal is open (re-frame state).

   Now async-aware with retry: Waits for modal to appear in app-db if not immediately present.

   Args:
   - world: World map
   - modal-type: Modal type keyword (e.g., :map, :files)
   - opts: Optional map with :timeout (default 3000ms)

   Returns: js/Promise that resolves with world when modal is open"
  ([world modal-type]
   (modal-open? world modal-type {}))
  ([world modal-type opts]
   (driver/log-step! world (str "Assert modal open: " modal-type))
   (-> (async/wait-for-modal-open world modal-type opts)
       (.then (fn [_]
                (is true (str "Modal " modal-type " should be open"))
                world))
       (.catch (fn [e]
                 (let [db @(:app-db world)
                       modals (:modals db)]
                   (throw (driver/create-test-error
                           world
                           (str "Modal not open: " modal-type)
                           {:expected-modal modal-type
                            :open-modals (keys modals)
                            :error (.-message e)}))))))))

(defn modal-closed?
  "Assert that a modal is closed (re-frame state).

   Args:
   - world: World map
   - modal-type: Modal type keyword

   Returns: World (unchanged)"
  [world modal-type]
  (driver/log-step! world (str "Assert modal closed: " modal-type))
  (let [db @(:app-db world)
        modals (:modals db)]
    (when (contains? modals modal-type)
      (throw (driver/create-test-error
              world
              (str "Modal still open: " modal-type)
              {:unexpected-modal modal-type
               :open-modals (keys modals)}))))
  world)

