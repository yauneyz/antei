(ns antei.dsl-events-test
  "Integration tests for DSL events and subscriptions in re-frame.

   These tests verify the complete flow from event dispatch through
   database updates to subscription notifications.

   Cider integration:
   - Use C-c C-t n to run all integration tests
   - Use re-frisk or re-frame-10x for visual debugging
   - REPL test individual flows with dispatch-test-events!"
  (:require [cljs.test :refer [deftest testing is use-fixtures async]]
            [re-frame.core :as rf]
            [day8.re-frame.test :as rf-test]
            [app.events.dsl]     ; Load event handlers
            [app.subs.dsl]       ; Load subscriptions
            [app.dsl.api :as api]
            [fixtures.core :as fixtures]
            [dev.repl-utils :as repl]))

;; =============================================================================
;; Test Setup and Fixtures
;; =============================================================================

(use-fixtures :each
  (fn [test-fn]
    ;; Setup clean re-frame state for each test
    (rf/clear-subscription-cache!)
    (rf-test/run-test-sync
     (rf/dispatch [:db/reset fixtures/sample-app-db])
     (test-fn))))

;; =============================================================================
;; Node Operation Integration Tests
;; =============================================================================

(deftest add-node-integration-test
  "Test complete flow: add-node event -> db update -> subscription notification."
  (rf-test/run-test-sync
   (testing "add new node to documents"
     (let [new-node-id :test-node-123
           node-attrs {:name "Test Integration Node" :type :document}]

       ;; Dispatch add-node event
       (rf/dispatch [:dsl/add-node :documents new-node-id node-attrs])

       ;; Verify database was updated
       (let [node-table @(rf/subscribe [:dsl/node-table :documents])]
         (is (contains? node-table new-node-id)
             "Node should be added to node table")
         (is (= node-attrs (select-keys (get node-table new-node-id) [:name :type]))
             "Node attributes should match"))

       ;; Verify subscription returns the new node
       (let [retrieved-node @(rf/subscribe [:dsl/node :documents new-node-id])]
         (is (= new-node-id (:id retrieved-node))
             "Retrieved node should have correct ID")
         (is (= (:name node-attrs) (:name retrieved-node))
             "Retrieved node should have correct name"))))

   (testing "add node with debugging"
     (println "DEBUG integration-test-add-node:"
              {:initial-db @(rf/subscribe [:db/get])
               :event [:dsl/add-node :documents :debug-node {:name "Debug Node"}]})

     (rf/dispatch [:dsl/add-node :documents :debug-node {:name "Debug Node"}])

     (println "DEBUG integration-test-result:"
              {:final-db @(rf/subscribe [:db/get])
               :new-node @(rf/subscribe [:dsl/node :documents :debug-node])}))))

(deftest update-node-integration-test
  "Test node update flow with subscription reactivity."
  (rf-test/run-test-sync
   (testing "update existing node"
     (let [node-id :node-1  ; From fixtures
           updates {:name "Updated Node Name" :description "Added description"}]

       ;; Get original node
       (let [original-node @(rf/subscribe [:dsl/node :documents node-id])]
         (is (some? original-node) "Original node should exist")

         ;; Dispatch update event
         (rf/dispatch [:dsl/update-node :documents node-id updates])

         ;; Verify subscription reflects changes
         (let [updated-node @(rf/subscribe [:dsl/node :documents node-id])]
           (is (= (:name updates) (:name updated-node))
               "Node name should be updated")
           (is (= (:description updates) (:description updated-node))
               "Node description should be added")
           (is (= (:type original-node) (:type updated-node))
               "Original type should be preserved")))))

   (testing "update non-existent node"
     (rf/dispatch [:dsl/update-node :documents :non-existent {:name "Should Not Exist"}])

     ;; Should not create a new node
     (is (nil? @(rf/subscribe [:dsl/node :documents :non-existent]))
         "Update should not create new node"))))

(deftest delete-node-integration-test
  "Test node deletion with subscription updates."
  (rf-test/run-test-sync
   (testing "delete existing node"
     (let [node-id :node-1]  ; From fixtures

       ;; Verify node exists initially
       (is (some? @(rf/subscribe [:dsl/node :documents node-id]))
           "Node should exist before deletion")

       ;; Dispatch delete event
       (rf/dispatch [:dsl/delete-node :documents node-id])

       ;; Verify node is removed
       (is (nil? @(rf/subscribe [:dsl/node :documents node-id]))
           "Node should be deleted")

       ;; Verify it's removed from all nodes subscription
       (let [all-nodes @(rf/subscribe [:dsl/all-nodes :documents])
             node-ids (set (map :id all-nodes))]
         (is (not (contains? node-ids node-id))
             "Deleted node should not appear in all-nodes"))))))

;; =============================================================================
;; Edge Operation Integration Tests
;; =============================================================================

(deftest add-edge-integration-test
  "Test complete edge addition flow."
  (rf-test/run-test-sync
   (testing "add edge between existing nodes"
     (let [parent-id :node-1
           child-id :node-2
           edge-attrs {:relationship :test-relationship :order 5}]

       ;; Dispatch add-edge event
       (rf/dispatch [:dsl/add-edge :documents :documents parent-id child-id edge-attrs])

       ;; Verify edge exists in edge table
       (let [edge-table @(rf/subscribe [:dsl/edge-table :documents :documents])
             edge-key [parent-id child-id]]
         (is (contains? edge-table edge-key)
             "Edge should exist in edge table")
         (is (= edge-attrs (get edge-table edge-key))
             "Edge attributes should match"))

       ;; Verify children subscription reflects new edge
       (let [children @(rf/subscribe [:dsl/children :documents :documents parent-id])]
         (is (contains? (set children) child-id)
             "Child should appear in parent's children"))

       ;; Verify parent subscription reflects new edge
       (let [parents @(rf/subscribe [:dsl/parents :documents :documents child-id])]
         (is (contains? (set parents) parent-id)
             "Parent should appear in child's parents"))))))

(deftest remove-edge-integration-test
  "Test edge removal and subscription updates."
  (rf-test/run-test-sync
   (testing "remove existing edge"
     ;; First add an edge to remove
     (rf/dispatch [:dsl/add-edge :documents :documents :node-1 :node-2 {:order 0}])

     ;; Verify it was added
     (is (contains? (set @(rf/subscribe [:dsl/children :documents :documents :node-1])) :node-2))

     ;; Remove the edge
     (rf/dispatch [:dsl/remove-edge :documents :documents :node-1 :node-2])

     ;; Verify removal
     (is (not (contains? (set @(rf/subscribe [:dsl/children :documents :documents :node-1])) :node-2))
         "Child should be removed from parent's children")

     (is (not (contains? (set @(rf/subscribe [:dsl/parents :documents :documents :node-2])) :node-1))
         "Parent should be removed from child's parents"))))

;; =============================================================================
;; Complex Workflow Integration Tests
;; =============================================================================

(deftest complete-document-workflow-test
  "Test a complete workflow: create document, add sections, link annotations."
  (rf-test/run-test-sync
   (testing "complete document creation workflow"
     (let [doc-id :workflow-doc
           section-id :workflow-section
           annotation-id :workflow-annotation]

       ;; Step 1: Create document
       (rf/dispatch [:dsl/add-node :documents doc-id
                     {:name "Workflow Test Document" :type :document}])

       ;; Step 2: Create section
       (rf/dispatch [:dsl/add-node :documents section-id
                     {:name "Introduction Section" :type :section}])

       ;; Step 3: Create annotation
       (rf/dispatch [:dsl/add-node :documents annotation-id
                     {:name "Key Finding" :type :annotation}])

       ;; Step 4: Link document -> section
       (rf/dispatch [:dsl/add-edge :documents :documents doc-id section-id
                     {:relationship :contains :order 0}])

       ;; Step 5: Link section -> annotation
       (rf/dispatch [:dsl/add-edge :documents :documents section-id annotation-id
                     {:relationship :references :order 0}])

       ;; Verify complete structure
       (let [doc-children @(rf/subscribe [:dsl/children :documents :documents doc-id])
             section-children @(rf/subscribe [:dsl/children :documents :documents section-id])]

         (is (= [section-id] doc-children)
             "Document should contain section")
         (is (= [annotation-id] section-children)
             "Section should reference annotation"))

       ;; Verify hierarchical queries work
       (let [all-descendants @(rf/subscribe [:dsl/all-descendants :documents :documents doc-id])]
         (is (contains? (set all-descendants) section-id)
             "Section should be descendant of document")
         (is (contains? (set all-descendants) annotation-id)
             "Annotation should be descendant of document"))

       ;; Debug the complete structure
       (println "DEBUG workflow-final-state:"
                {:document @(rf/subscribe [:dsl/node :documents doc-id])
                 :section @(rf/subscribe [:dsl/node :documents section-id])
                 :annotation @(rf/subscribe [:dsl/node :documents annotation-id])
                 :doc-children doc-children
                 :section-children section-children
                 :full-db @(rf/subscribe [:db/get])})))))

;; =============================================================================
;; Error Handling Integration Tests
;; =============================================================================

(deftest error-handling-integration-test
  "Test error handling in event flows."
  (rf-test/run-test-sync
   (testing "graceful handling of invalid operations"
     ;; Try to add edge with non-existent nodes
     ;; (This should be handled gracefully by the event system)
     (let [initial-errors @(rf/subscribe [:ui/errors])]

       (rf/dispatch [:dsl/add-edge :documents :documents :non-existent-1 :non-existent-2 {}])

       ;; Verify system remains stable (exact error handling depends on implementation)
       (let [final-db @(rf/subscribe [:db/get])]
         (is (map? final-db) "Database should remain valid after error"))))))

;; =============================================================================
;; Performance Integration Tests
;; =============================================================================

(deftest subscription-performance-test
  "Test subscription performance under load."
  (rf-test/run-test-sync
   (testing "multiple rapid updates don't cause issues"
     (let [start-time (.now js/Date)]

       ;; Add many nodes rapidly
       (dotimes [i 50]
         (rf/dispatch [:dsl/add-node :documents
                       (keyword (str "perf-node-" i))
                       {:name (str "Performance Node " i) :type :document}]))

       ;; Verify all nodes were added
       (let [all-nodes @(rf/subscribe [:dsl/all-nodes :documents])
             end-time (.now js/Date)
             duration (- end-time start-time)]

         (is (>= (count all-nodes) 54) ; 4 from fixtures + 50 added
             "All nodes should be present")
         (is (< duration 1000)
             "Operations should complete quickly"))))))

;; =============================================================================
;; REPL Development and Debugging Support
;; =============================================================================

(comment
  ;; REPL usage examples for integration testing

  ;; Run complete integration test suite
  (cljs.test/run-tests 'antei.dsl-events-test)

  ;; Test individual workflow in REPL
  (do
    (rf/clear-subscription-cache!)
    (rf/dispatch-sync [:db/reset fixtures/sample-app-db])

    ;; Add a test node
    (rf/dispatch-sync [:dsl/add-node :documents :repl-test {:name "REPL Test Node"}])

    ;; Check result
    @(rf/subscribe [:dsl/node :documents :repl-test]))

  ;; Debug
  (println "DEBUG repl-debug:"
           {:initial-state @(rf/subscribe [:db/get])
            :nodes @(rf/subscribe [:dsl/all-nodes :documents])})

  ;; Test complete workflow interactively
  (repl/dispatch-test-events!
   [[:dsl/add-node :documents :interactive-doc {:name "Interactive Document"}]
    [:dsl/add-node :documents :interactive-section {:name "Interactive Section"}]
    [:dsl/add-edge :documents :documents :interactive-doc :interactive-section {:order 0}]]))