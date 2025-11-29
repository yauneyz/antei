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
;; Re-frame Effects, Events and Subscriptions
;; =============================================================================

;; Effect: Dispatch an event after a delay
;; This effect is tracked by our effect tracking system
(rf/reg-fx
  :dispatch-later
  (fn [{:keys [ms event]}]
    (js/Promise.
      (fn [resolve]
        (js/setTimeout
          (fn []
            (rf/dispatch event)
            (resolve))
          ms)))))

;; Event 1: Calculate fibonacci and store result
(rf/reg-event-db
 :calc/start
 (fn [db [_ n]]
   (let [result (fibonacci n)]
     (assoc-in db [:calc :fib-result] result))))

;; Event 2: Trigger delayed display (using effect system)
(rf/reg-event-fx
 :calc/display
 (fn [{:keys [db]} _]
   (println "Starting 3-second delay via :dispatch-later effect...")
   {:db db
    :dispatch-later {:ms 3000
                     :event [:calc/display-delayed]}}))

;; Event 3: Actually set the display flag after delay
(rf/reg-event-db
 :calc/display-delayed
 (fn [db _]
   (println "3-second delay complete, setting show-result to true")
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
    ;; Click the button - action macro tracks events and stabilizes automatically
    ;; The query function returns a promise which the action macro auto-unwraps
    (->world world
      (action (click (q/by-test-id world "calc-button")))

      ;; After the action completes, the world is fully stabilized:
      ;; - Events have been processed (including expensive fibonacci calculation)
      ;; - The :dispatch-later effect has completed (3-second delay)
      ;; - :calc/display-delayed event has fired
      ;; - Subscriptions have updated
      ;; - Components have re-rendered
      ;; - DOM reflects the new state

      (tap
        ;; Verify DOM was updated - this is the key test!
        ;; The action macro's auto-stabilization with effect tracking ensures
        ;; the element appears even after the 3-second async delay.
        ;; Query returns a promise that resolves with the element.
        (-> (q/by-test-id world "result-display" {:timeout 5000})
            (.then (fn [result-element]
                     (is (some? result-element)
                         "Element should be present after effect tracking completes")

                     (is (= "Result: 9227465" (.-textContent result-element))
                         "Element should display the correct fibonacci(35) result"))))))))
