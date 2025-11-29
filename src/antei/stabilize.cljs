(ns antei.stabilize
  "World stabilization utilities for ensuring DOM updates after state changes.

  After re-frame events or user interactions, the world must stabilize to ensure:
  1. Re-frame subscriptions have recomputed
  2. Reagent has scheduled component re-renders
  3. React has executed those re-renders
  4. DOM queries will see the updated state

  This module provides the core stabilization logic used by the action macro."
  (:require [reagent.core :as r]))

(defn stabilize!
  "Stabilize the world after state changes.

  Ensures re-frame subscriptions propagate to components and DOM is updated.

  This function is called AFTER all re-frame events have been processed
  (guaranteed by the event tracking in the action macro), so we only need
  to ensure Reagent reactions update and components re-render.

  Process:
  1. Flush Reagent to process any pending renders
  2. Re-render the root component to pick up new subscription values
  3. Flush again to ensure rerender completes

  No setTimeout needed - re-frame events are already complete when this runs.

  Args:
    world - World map containing :rerender function and :root component

  Returns:
    Promise that resolves to the updated world after stabilization

  Usage:
    (-> world
        (some-action)
        (stabilize!))

  Note: This is typically called automatically by the action macro.
  Direct use is only needed for custom actions outside the DSL."
  [world]
  ;; First flush: process any pending Reagent renders
  (r/flush)

  ;; Re-render the component to pick up new subscription values
  ;; This is critical because subscriptions only create reactive dependencies
  ;; during render - we need to trigger a new render cycle
  (when-let [rerender (:rerender world)]
    (when-let [root (:root world)]
      (let [react-element (r/as-element [root])]
        (rerender react-element))))

  ;; Second flush: ensure the rerender completes
  (r/flush)

  ;; All done - events are already processed, subscriptions have updated
  (js/Promise.resolve world))
