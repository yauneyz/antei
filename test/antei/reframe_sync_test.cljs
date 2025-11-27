(ns antei.reframe-sync-test
  "Stress test for re-frame event/subscription/DOM synchronization.

   This test verifies that `run-test-sync` properly ensures re-frame events
   are fully processed (including expensive computations, subscription updates,
   and React re-renders) before queries run.

   The test flow:
   1. Dispatch event that does expensive fibonacci calculation
   2. Dispatch second event that sets display flag
   3. Query for DOM element that only renders when both are complete
   4. Element should be found immediately (no async retry needed)"
  (:require [cljs.test :refer-macros [deftest is testing]]
            [antei.macros :refer-macros [defantei]]
            [antei.rf-interceptor]
            [antei.driver]
            [re-frame.core :as rf]
            [reagent.core :as r]
            [day8.re-frame.test :as rf-test]))


(def rtl (js/require "@testing-library/react"))

;; =============================================================================
;; Test Component
;; =============================================================================

(defn fibonacci
  "Calculate fibonacci number recursively (intentionally slow for n > 30)."
  [n]
  (if (<= n 1)
    n
    (+ (fibonacci (- n 1))
       (fibonacci (- n 2)))))

(defn result-display
  "Component that only renders when both calculation is done AND display flag is set."
  []
  (let [display-data @(rf/subscribe [:calc/display-data])]
    (when (:show? display-data)
      [:div {:data-testid "result-display"}
       (str "Result: " (:value display-data))])))

;; =============================================================================
;; Re-frame Events and Subscriptions
;; =============================================================================

;; Event 1: Calculate fibonacci and store result
(rf/reg-event-db
 :calc/start
 (fn [db [_ n]]
   (let [result (fibonacci n)]
     (assoc-in db [:calc :fib-result] result))))

;; Event 2: Set display flag to true
(rf/reg-event-db
 :calc/display
 (fn [db _]
   (assoc-in db [:calc :show-result] true)))

;; Subscription: Returns display data when both result exists and show flag is true
(rf/reg-sub
 :calc/display-data
 (fn [db _]
   (let [result (get-in db [:calc :fib-result])
         show? (get-in db [:calc :show-result])]
     (when (and result show?)
       {:show? true
        :value result}))))

;; =============================================================================
;; Test
;; =============================================================================

(defantei reframe-sync-stress-test
  {:root result-display}

  (testing "run-test-sync ensures events complete before queries"
    ;; Dispatch expensive calculation (fib(35) takes ~100-200ms)
    (rf/dispatch-sync [:calc/start 35])

    ;; Dispatch display flag
    (rf/dispatch-sync [:calc/display])

    ;; Flush Reagent to trigger re-render
    (r/flush)

    ;; Debug: check app-db state
    (let [db @(:app-db world)]
      (js/console.log "App-DB after events:" (pr-str db))
      (is (= 9227465 (get-in db [:calc :fib-result]))
          "Fibonacci result should be in app-db")
      (is (true? (get-in db [:calc :show-result]))
          "Show flag should be true"))

    ;; Debug: check subscription
    (let [display-data @(rf/subscribe [:calc/display-data])]
      (js/console.log "Subscription data:" (pr-str display-data))
      (is (some? display-data) "Subscription should return data"))

    ;; Query should succeed immediately because run-test-sync ensures:
    ;; 1. Both events have been processed
    ;; 2. Subscription has updated
    ;; 3. React has re-rendered the component
    (let [queries (:queries world)
          result-element (.queryByTestId queries "result-display")]

      (when-not result-element
        (js/console.log "DOM:" ((:pretty-dom world))))

      (is (some? result-element)
          "Element should be present immediately after events complete")

      (when result-element
        (is (= "Result: 9227465" (.-textContent result-element))
            "Element should display the correct fibonacci(35) result")))))
