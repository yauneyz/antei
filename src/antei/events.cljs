(ns antei.events
  "Test-specific re-frame events for integration tests.

   These events provide testing utilities that don't rely on Electron APIs."
  (:require [re-frame.core :as rf]))

(rf/reg-event-db
 :test/reset-db
 (fn [db [_ new-db]]
   (or new-db {})))

(rf/reg-event-db
 :test/merge-db
 (fn [db [_ partial-db]]
   (merge db partial-db)))

;; =============================================================================
;; Testing Utilities
;; =============================================================================

(rf/reg-event-db
 :test/set-path
 (fn [db [_ path value]]
   (assoc-in db path value)))

(rf/reg-event-db
 :test/dissoc-path
 (fn [db [_ path]]
   (if (= (count path) 1)
     (dissoc db (first path))
     (update-in db (butlast path) dissoc (last path)))))

;; =============================================================================
;; Mock Events (for testing event handling)
;; =============================================================================

(rf/reg-event-fx
 :test/dispatch-later
 (fn [_ [_ ms event-vec]]
   {:dispatch-later [{:ms ms :dispatch event-vec}]}))

(rf/reg-event-fx
 :test/dispatch-n
 (fn [_ [_ event-vecs]]
   {:dispatch-n event-vecs}))
