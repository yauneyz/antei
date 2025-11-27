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

  Process:
  1. Flush Reagent to process any pending renders
  2. Re-render the root component to pick up new subscription values
  3. Flush again to ensure rerender completes
  4. Wait 50ms for subscription propagation (Reagent batches renders asynchronously)
  5. Final flush to process any batched renders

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
  (js/Promise.
   (fn [resolve]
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

     ;; Wait for subscription propagation
     ;; Reagent batches renders using requestAnimationFrame (16ms in browsers,
     ;; stubbed to setTimeout in JSDOM). 50ms provides a comfortable buffer
     ;; for subscription recalculation and render batching to complete.
     (js/setTimeout
      (fn []
        ;; Final flush: process any batched renders
        (r/flush)
        (resolve world))
      50))))
