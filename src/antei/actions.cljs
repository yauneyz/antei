(ns antei.actions
  "User interaction actions for UI integration tests.

   All actions:
   - Take world or a promise resolving to world as the first argument
   - Return a js/Promise resolving to the updated world
   - Log each step for rich failure context
   - Use the shared @testing-library/user-event instance from the world"
  (:require [reagent.core :as r]
            [applied-science.js-interop :as j]
            [antei.driver :as driver]
            [antei.dsl :as dsl]))

(defn- ensure-element
  [world action element]
  (or element
      (throw (driver/create-test-error
              world
              (str "Action '" action "' requires a target element")
              {:action action}))))

(defn- ensure-user [world action]
  (or (:user world)
      (throw (driver/create-test-error
              world
              (str "Action '" action "' requires user-event instance on world")
              {:action action}))))

(defn- finalize
  "Normalize `result` to a promise, flush the UI, ensure stability, and return the world.

   After user interactions, we:
   1. Wait for the user-event promise to resolve
   2. Flush Reagent to process subscription updates
   3. Add a small delay for re-frame subscription propagation
   4. Flush again to render components with fresh subscription values

   This ensures re-frame subscriptions have time to propagate to components."
  [world result]
  (.then (dsl/->promise result)
         (fn [_]
           ;; First flush: process immediate subscription updates
           (r/flush)
           ;; Return a promise that resolves after stability
           (js/Promise.
            (fn [resolve]
              ;; Small delay for re-frame subscription recalculation
              (js/setTimeout
               (fn []
                 ;; Second flush: render with fresh subscriptions
                 (r/flush)
                 (resolve world))
               10))))))

(defn- invoke-user
  "Invoke a user-event method with the provided args."
  [world action method & args]
  (let [user (ensure-user world action)]
    (apply j/call user method args)))

;; =============================================================================
;; Click Actions
;; =============================================================================

(defn click
  "Click on an element and resolve with the updated world."
  [world element]
  (let [target (ensure-element world "click" element)]
    (driver/log-step! world (str "Click: " (j/get target :tagName)))
    (finalize world (invoke-user world "click" :click target))))

(defn double-click
  "Double-click on an element."
  [world element]
  (let [target (ensure-element world "double-click" element)]
    (driver/log-step! world (str "Double-click: " (j/get target :tagName)))
    (finalize world (invoke-user world "double-click" :dblClick target))))

(defn right-click
  "Right-click on an element."
  [world element]
  (let [target (ensure-element world "right-click" element)]
    (driver/log-step! world (str "Right-click: " (j/get target :tagName)))
    (finalize world (invoke-user world "right-click" :click target #js {:button 2}))))

;; =============================================================================
;; Keyboard Actions
;; =============================================================================

(defn type-text
  "Type text into an element (usually an input)."
  [world element text]
  (let [target (ensure-element world "type-text" element)]
    (driver/log-step! world (str "Type: \"" text "\""))
    (finalize world (invoke-user world "type-text" :type target text))))

(defn clear-input
  "Clear an input field."
  [world element]
  (let [target (ensure-element world "clear-input" element)]
    (driver/log-step! world "Clear input")
    (finalize world (invoke-user world "clear-input" :clear target))))

(defn press-key
  "Press a keyboard key (e.g. \"Enter\", \"Escape\", \"Tab\")."
  [world key]
  (driver/log-step! world (str "Press key: " key))
  (finalize world (invoke-user world "press-key" :keyboard (str "{" key "}"))))

;; Convenience wrappers
(defn press-escape [world]
  (press-key world "Escape"))

(defn press-enter [world]
  (press-key world "Enter"))

;; =============================================================================
;; Select Actions
;; =============================================================================

(defn select-option
  "Select an option from a <select> element."
  [world element option]
  (let [target (ensure-element world "select-option" element)]
    (driver/log-step! world (str "Select option: " option))
    (finalize world (invoke-user world "select-option" :selectOptions target option))))

(defn check-checkbox
  "Ensure a checkbox or radio button is checked."
  [world element]
  (let [target (ensure-element world "check-checkbox" element)]
    (driver/log-step! world "Check checkbox")
    (if (j/get target :checked)
      (dsl/->promise world)
      (click world target))))

(defn uncheck-checkbox
  "Ensure a checkbox is unchecked."
  [world element]
  (let [target (ensure-element world "uncheck-checkbox" element)]
    (driver/log-step! world "Uncheck checkbox")
    (if (j/get target :checked)
      (click world target)
      (dsl/->promise world))))

;; =============================================================================
;; Hover Actions
;; =============================================================================

(defn hover
  "Hover over an element."
  [world element]
  (let [target (ensure-element world "hover" element)]
    (driver/log-step! world (str "Hover: " (j/get target :tagName)))
    (finalize world (invoke-user world "hover" :hover target))))

(defn unhover
  "Remove hover from an element."
  [world element]
  (let [target (ensure-element world "unhover" element)]
    (driver/log-step! world (str "Unhover: " (j/get target :tagName)))
    (finalize world (invoke-user world "unhover" :unhover target))))

;; =============================================================================
;; Focus Actions
;; =============================================================================

(defn focus-element
  "Focus on an element."
  [world element]
  (let [target (ensure-element world "focus-element" element)]
    (driver/log-step! world (str "Focus: " (j/get target :tagName)))
    (finalize world (do (j/call target :focus)
                        (js/Promise.resolve nil)))))

(defn blur-element
  "Remove focus from an element."
  [world element]
  (let [target (ensure-element world "blur-element" element)]
    (driver/log-step! world (str "Blur: " (j/get target :tagName)))
    (finalize world (do (j/call target :blur)
                        (js/Promise.resolve nil)))))

;; =============================================================================
;; Compound Actions
;; =============================================================================

(defn fill-input
  "Clear an input and then type text."
  [world element text]
  (let [target (ensure-element world "fill-input" element)]
    (driver/log-step! world (str "Fill input: \"" text "\""))
    (dsl/chain (clear-input world target)
               (fn [w] (type-text w target text)))))

(defn click-and-type
  "Click on an element and type text."
  [world element text]
  (let [target (ensure-element world "click-and-type" element)]
    (dsl/chain (click world target)
               (fn [w] (type-text w target text)))))

;; =============================================================================
;; Wait Actions
;; =============================================================================

(defn wait-ms
  "Wait for a specified number of milliseconds.

   Use sparingly - prefer async assertions that wait for specific conditions."
  [world ms]
  (driver/log-step! world (str "Wait: " ms "ms"))
  (js/Promise.
   (fn [resolve]
     (js/setTimeout
      (fn []
        (r/flush)
        (resolve world))
      ms))))
