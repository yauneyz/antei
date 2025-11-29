(ns antei.dsl
  "Runtime helpers for the integration testing DSL.

  These helpers keep the world threading ergonomic while actions
  return promises."
  (:require [applied-science.js-interop :as j]))

(defn promise? [v]
  (instance? js/Promise v))

(defn ->promise
  "Coerce `v` into a js/Promise."
  [v]
  (if (promise? v)
    v
    (js/Promise.resolve v)))

(defn chain
  "Thread the world (or a promise of a world) through `step-fn`.

  Ensures we always return a promise so callers can compose steps
  without worrying about async boundaries."
  [world-or-promise step-fn]
  (.then (->promise world-or-promise)
         (fn [world]
           (let [result (step-fn world)]
             (->promise result)))))

(defn tap*
  "Like `chain` but keeps the original world after running `step-fn`.

  Useful for logging side-effects in the middle of a pipeline."
  [world-or-promise step-fn]
  (println "tap* called with world-or-promise:" world-or-promise)
  (chain world-or-promise
         (fn [world]
           (println "tap* inner function called with world:" world)
           (let [result (step-fn world)]
             (println "step-fn returned:" result)
             (-> result
                 (->promise)
                 (.then (fn [_]
                          (println "tap* returning world")
                          world)))))))

(defn realize
  "Ensure the input resolves to a world promise.

  Good starting point for pipelines: `(realize world)` returns a promise."
  [world-or-promise]
  (->promise world-or-promise))
