(ns antei.actions
  "User interaction actions for UI integration tests.

   All actions:
   - Take world or a promise resolving to world as the first argument
   - Return a js/Promise resolving to the updated world
   - Log each step for rich failure context
   - Use the shared @testing-library/user-event instance from the world

   Note: Stabilization (ensuring re-frame subscriptions propagate and DOM updates)
   is handled automatically by the action macro, not by individual actions."
  (:require [reagent.core :as r]
            [applied-science.js-interop :as j]
            [antei.driver :as driver]
            [antei.dsl :as dsl]
            [antei.queries :as q]
            [antei.stabilize :as stabilize]))

(defn- ensure-element
  [world action element]
  (or element
      (throw (driver/create-test-error
               world
               (str "Action '" action "' requires a target element")
               {:action action}))))

(defn- ensure-user
  [world action]
  (or (:user world)
      (throw (driver/create-test-error
               world
               (str "Action '" action "' requires user-event instance on world")
               {:action action}))))

(defn- invoke-user
  "Invoke a user-event method and return world (not the user-event result).

  This handles the promise → world conversion so individual actions don't need to."
  [world action method & args]
  (let [user (ensure-user world action)]
    (.then (apply j/call user method args) (fn [_] world))))

;; =============================================================================
;; Click Actions
;; =============================================================================

(defn click
  "Click on an element and resolve with the updated world.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-button\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "click" element)]
                 (driver/log-step! world
                                   (str "Click: " (j/get target :tagName)))
                 (invoke-user world "click" :click target))))))

(defn double-click
  "Double-click on an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-button\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "double-click" element)]
                 (driver/log-step! world
                                   (str "Double-click: "
                                        (j/get target :tagName)))
                 (invoke-user world "double-click" :dblClick target))))))

(defn right-click
  "Right-click on an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-element\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then
        (fn [element]
          (let [target (ensure-element world "right-click" element)]
            (driver/log-step! world
                              (str "Right-click: " (j/get target :tagName)))
            (dsl/chain
              (invoke-user world "right-click" :click target #js {:button 2})
              (fn [w]
                (when (exists? js/MouseEvent)
                  (j/call target
                          :dispatchEvent
                          (js/MouseEvent. "contextmenu"
                                          #js {:bubbles true, :button 2})))
                (dsl/->promise w))))))))

;; =============================================================================
;; Keyboard Actions
;; =============================================================================

(defn type-text
  "Type text into an element (usually an input).

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id text]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "type-text" element)]
                 (driver/log-step! world (str "Type: \"" text "\""))
                 (invoke-user world "type-text" :type target text))))))

(defn clear-input
  "Clear an input field.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "clear-input" element)]
                 (driver/log-step! world "Clear input")
                 (when (j/get target :focus) (j/call target :focus))
                 (j/assoc! target :value "")
                 (doseq [type ["input" "change"]]
                   (j/call target
                           :dispatchEvent
                           (js/Event. type #js {:bubbles true})))
                 (dsl/->promise world))))))

(defn press-key
  "Press a keyboard key (e.g. \"Enter\", \"Escape\", \"Tab\")."
  [world key]
  (driver/log-step! world (str "Press key: " key))
  (invoke-user world "press-key" :keyboard (str "{" key "}")))

;; Convenience wrappers
(defn press-escape [world] (press-key world "Escape"))

(defn press-enter [world] (press-key world "Enter"))

;; =============================================================================
;; Select Actions
;; =============================================================================

(defn select-option
  "Select an option from a <select> element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-select\")
   - A query function (fn [world] ...)"
  [world element-or-test-id option]
  (->
    (q/resolve-element world element-or-test-id)
    (.then
      (fn [element]
        (let [target (ensure-element world "select-option" element)]
          (driver/log-step! world (str "Select option: " option))
          (invoke-user world "select-option" :selectOptions target option))))))

(defn check-checkbox
  "Ensure a checkbox or radio button is checked.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-checkbox\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "check-checkbox" element)]
                 (driver/log-step! world "Check checkbox")
                 (if (j/get target :checked)
                   (dsl/->promise world)
                   (click world target)))))))

(defn uncheck-checkbox
  "Ensure a checkbox is unchecked.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-checkbox\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "uncheck-checkbox" element)]
                 (driver/log-step! world "Uncheck checkbox")
                 (if (j/get target :checked)
                   (click world target)
                   (dsl/->promise world)))))))

;; =============================================================================
;; Hover Actions
;; =============================================================================

(defn hover
  "Hover over an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-element\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "hover" element)]
                 (driver/log-step! world
                                   (str "Hover: " (j/get target :tagName)))
                 (invoke-user world "hover" :hover target))))))

(defn unhover
  "Remove hover from an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-element\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "unhover" element)]
                 (driver/log-step! world
                                   (str "Unhover: " (j/get target :tagName)))
                 (invoke-user world "unhover" :unhover target))))))

;; =============================================================================
;; Focus Actions
;; =============================================================================

(defn focus-element
  "Focus on an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "focus-element" element)]
                 (driver/log-step! world
                                   (str "Focus: " (j/get target :tagName)))
                 (j/call target :focus)
                 ;; Dispatch focus and focusin events to trigger React
                 ;; synthetic event handlers
                 (let [focus-event (js/Event. "focus" #js {:bubbles false})
                       focusin-event (js/Event. "focusin" #js {:bubbles true})]
                   (j/call target :dispatchEvent focus-event)
                   (j/call target :dispatchEvent focusin-event))
                 (js/Promise.resolve world))))))

(defn blur-element
  "Remove focus from an element.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id]
  (-> (q/resolve-element world element-or-test-id)
      (.then (fn [element]
               (let [target (ensure-element world "blur-element" element)]
                 (driver/log-step! world (str "Blur: " (j/get target :tagName)))
                 (j/call target :blur)
                 ;; Dispatch blur and focusout events to trigger React
                 ;; synthetic event handlers
                 (let [blur-event (js/Event. "blur" #js {:bubbles false})
                       focusout-event (js/Event. "focusout"
                                                 #js {:bubbles true})]
                   (j/call target :dispatchEvent blur-event)
                   (j/call target :dispatchEvent focusout-event))
                 (js/Promise.resolve world))))))

;; =============================================================================
;; Compound Actions
;; =============================================================================

(defn fill-input
  "Clear an input and then type text.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id text]
  (->
    (q/resolve-element world element-or-test-id)
    (.then
      (fn [element]
        (let [target (ensure-element world "fill-input" element)]
          (driver/log-step! world (str "Fill input: \"" text "\""))
          ;; Clear the input directly
          (when (j/get target :focus) (j/call target :focus))
          (j/assoc! target :value "")
          (doseq [type ["input" "change"]]
            (j/call target :dispatchEvent (js/Event. type #js {:bubbles true})))
          ;; Flush reagent and wait a tick for events to process
          (r/flush)
          (js/Promise.
            (fn [resolve]
              (js/setTimeout
                (fn []
                  ;; Flush again and stabilize before typing
                  (r/flush)
                  (-> (stabilize/stabilize! world)
                      (.then
                        (fn [w]
                          (resolve
                            (invoke-user w "fill-input" :type target text))))))
                10))))))))

(defn click-and-type
  "Click on an element and type text.

   element-or-test-id can be:
   - A DOM element
   - A test-id string (e.g., \"my-input\")
   - A query function (fn [world] ...)"
  [world element-or-test-id text]
  (-> (q/resolve-element world element-or-test-id)
      (.then
        (fn [element]
          (let [target (ensure-element world "click-and-type" element)]
            ;; Click then wait for events to process before typing
            (-> (invoke-user world "click" :click target)
                (.then
                  (fn [w]
                    ;; Flush and wait a tick
                    (r/flush)
                    (js/Promise. (fn [resolve]
                                   (js/setTimeout (fn []
                                                    ;; Flush again and
                                                    ;; stabilize before
                                                    ;; typing
                                                    (r/flush)
                                                    (-> (stabilize/stabilize! w)
                                                        (.then (fn [w2]
                                                                 (resolve
                                                                   (invoke-user
                                                                     w2
                                                                     "type"
                                                                     :type
                                                                     target
                                                                     text))))))
                                                  10)))))))))))

;; =============================================================================
;; Wait Actions
;; =============================================================================

(defn wait-ms
  "Wait for a specified number of milliseconds.

   Use sparingly - prefer async assertions that wait for specific conditions."
  [world ms]
  (driver/log-step! world (str "Wait: " ms "ms"))
  (js/Promise. (fn [resolve]
                 (js/setTimeout (fn [] (r/flush) (resolve world)) ms))))
