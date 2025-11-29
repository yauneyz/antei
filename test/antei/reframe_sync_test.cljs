(ns antei.reframe-sync-test
  "Stress test for re-frame event/subscription/DOM synchronization.

   This test verifies that the action macro's auto-stabilization ensures:
   - Re-frame events are fully processed (including expensive computations)
   - Subscriptions update and propagate to components
   - React re-renders components with new state
   - DOM queries find elements immediately after actions

   The test flow:
   1. Click button that dispatches fibonacci calculation event
   2. Events fire, subscriptions update, DOM renders
   3. Query for result element - should be found immediately"
  (:require [cljs.test :refer-macros [is testing]]
            [antei.macros :refer-macros [defantei]]
            [antei.dsl :refer-macros [->world action tap]]
            [antei.sync]
            [antei.stabilize]
            [antei.rf-interceptor]
            [antei.driver]
            [antei.queries :as q]
            [antei.actions :refer [click]]
            [re-frame.core :as rf]
            [reagent.core :as r]))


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

(defn test-component
  "Test component with a button that triggers expensive re-frame computation."
  []
  (let [display-data @(rf/subscribe [:calc/display-data])]
    [:div
     ;; Button that triggers the fibonacci calculation when clicked
     [:button {:data-testid "calc-button"
               :on-click #(do
                           (rf/dispatch [:calc/start 35])
                           (rf/dispatch [:calc/display]))}
      "Calculate Fibonacci"]

     ;; Result only renders when both calculation is done AND display flag is set
     (when (:show? display-data)
       [:div {:data-testid "result-display"}
        (str "Result: " (:value display-data))])]))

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
  {:root test-component}

  (testing "action macro auto-stabilizes after user interactions"
    (println "Starting test")
    ;; Click the button - action macro tracks events and stabilizes automatically
    (let [result (->world world
                   (action (click (.getByTestId ^js (:queries world) "calc-button")))

                   ;; After the action completes, the world is fully stabilized:
                   ;; - Events have been processed (including expensive fibonacci calculation)
                   ;; - Subscriptions have updated
                   ;; - Components have re-rendered
                   ;; - DOM reflects the new state

                   (tap
                     (println "TAP CALLBACK RUNNING!")
                     ;; Verify app-db was updated by events
                     (let [db @(:app-db world)]
                       (println "DB in tap:" db)
                       (is (= 9227465 (get-in db [:calc :fib-result]))
                           "Fibonacci result should be in app-db")
                       (is (true? (get-in db [:calc :show-result]))
                           "Show flag should be true"))

                     ;; Verify subscription reacted to app-db changes
                     (let [display-data @(rf/subscribe [:calc/display-data])]
                       (is (some? display-data) "Subscription should return data"))

                     ;; Verify DOM was updated - this is the key test!
                     ;; The action macro's auto-stabilization ensures the element is present
                     (let [result-element (.getByTestId ^js (:queries world) "result-display")]
                       (is (some? result-element)
                           "Element should be present immediately after action completes")

                       (is (= "Result: 9227465" (.-textContent result-element))
                           "Element should display the correct fibonacci(35) result"))))]
      (println "Result:" result)
      (println "Is promise?" (instance? js/Promise result))
      result)))
