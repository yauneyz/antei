(ns antei.actions-queries-test
  (:require [clojure.string :as str]
            [cljs.test :refer-macros [is testing]]
            [antei.macros :refer-macros [defantei]]
            [antei.dsl :as dsl :refer-macros [action check]]
            [antei.stabilize]
            [antei.sync]
            [antei.actions]
            [antei.fixture.app :as fixture]
            [antei.queries :as q]))

(defn- queries ^js [world] (:queries world))

(defn- button
  [world name]
  (.getByRole ^js (queries world) "button" #js {:name name}))

(defn- by-test-id [world test-id] (.getByTestId ^js (queries world) test-id))

(defn- by-label [world label] (.getByLabelText ^js (queries world) label))

(defantei
  fixture-actions-test
  {:root fixture/root}
  (testing "every action drives the fixture UI"
    (let [name-input (by-label world "Task Name")
          note-field (by-test-id world "note-field")
          priority-select (by-test-id world "priority-select")
          urgent-checkbox (by-test-id world "urgent-checkbox")
          hover-target (by-test-id world "hover-target")
          search-input (by-test-id world "search-input")
          shortcut-input (by-test-id world "shortcut-input")
          add-task-btn (button world "Add Task")
          open-dialog-btn (button world "Open Details")
          double-target (by-test-id world "double-target")
          context-target (by-test-id world "context-target")
          wait-ms-value 20]
      (action (type-text name-input "fixturetask"))
      (action (click-and-type note-field "Detailed notes"))
      (testing "type-text and click-and-type update form fields"
        (let [db @(:app-db world)]
          (is (not (str/blank? (get-in db [::fixture/form :title]))))
          (is (not (str/blank? (get-in db [::fixture/form :notes]))))))
      (action (clear-input name-input))
      (testing "clear-input empties the task title"
        (is (= "" (get-in @(:app-db world) [::fixture/form :title]))))
      (action (type-text name-input "fixturetask"))
      (action (select-option priority-select "high"))
      (action (check-checkbox urgent-checkbox))
      (testing "select-option and check-checkbox drive state"
        (let [db @(:app-db world)]
          (is (= "high" (get-in db [::fixture/form :priority])))
          (is (true? (get db ::fixture/urgent?)))))
      (action (uncheck-checkbox urgent-checkbox))
      (testing "uncheck-checkbox clears the urgent flag"
        (is (false? (get @(:app-db world) ::fixture/urgent?))))
      (action (hover hover-target))
      (testing "hover shows preview content"
        (let [db @(:app-db world)]
          (is (true? (get db ::fixture/tooltip-visible?)))
          (is (some? (.getByTestId ^js (queries world)
                                   "hover-preview")))))
      (action (unhover hover-target))
      (testing "unhover hides the preview"
        (let [db @(:app-db world)]
          (is (false? (get db ::fixture/tooltip-visible?)))
          (is (nil? (.queryByTestId ^js (queries world)
                                    "hover-preview")))))
      (action (focus-element search-input))
      (action (fill-input search-input "groceries"))
      (action (blur-element search-input))
      (testing "fill-input updates text and blur tracks focus transitions"
        (let [db @(:app-db world)]
          (is (not (str/blank? (get db ::fixture/search))))
          (is (= :search (get-in db [::fixture/focus :active])))
          (is (= :search (get-in db [::fixture/focus :last-blur])))))
      (action (focus-element shortcut-input))
      (testing "focus-element can move focus to the shortcut input"
        (is (= :shortcuts
               (get-in @(:app-db world) [::fixture/focus :active]))))
      (action (press-key "ArrowDown"))
      (testing "press-key records the last key press"
        (let [db @(:app-db world)]
          (is (= "ArrowDown" (get db ::fixture/last-key)))
          (is (= "Last key: ArrowDown"
                 (.-textContent (.getByTestId ^js (queries world)
                                              "last-key"))))))
      (action (press-enter))
      (testing "press-enter toggles the enter shortcut indicator"
        (let [db @(:app-db world)]
          (is (true? (get-in db [::fixture/shortcuts :enter])))
          (is (some? (.getByTestId ^js (queries world)
                                   "enter-result")))))
      (action (click open-dialog-btn))
      (testing "click opens the dialog"
        (let [db @(:app-db world)]
          (is (true? (get-in db [::fixture/dialog :open?])))
          (is (some? (.getByTestId ^js (queries world)
                                   "task-dialog")))))
      (action (focus-element shortcut-input))
      (action (press-escape))
      (testing "press-escape closes the dialog and sets the escape flag"
        (let [db @(:app-db world)]
          (is (true? (get-in db [::fixture/shortcuts :escape])))
          (is (false? (get-in db [::fixture/dialog :open?])))
          (is (nil? (.queryByTestId ^js (queries world)
                                    "task-dialog")))))
      (action (click add-task-btn))
      (testing "click triggers task creation"
        (let [db @(:app-db world)
              tasks (get db ::fixture/tasks)
              count-node (.getByTestId ^js (queries world) "task-count")]
          (is (= 1 (count tasks)))
          (is (= "" (get-in db [::fixture/form :title])))
          (is (= "Tasks: 1" (.-textContent count-node)))))
      (action (double-click double-target))
      (action (right-click context-target))
      (testing "double-click and right-click update their areas"
        (let [db @(:app-db world)]
          (is (= 1 (get db ::fixture/double-count)))
          (is (some? (.getByTestId ^js (queries world) "double-count")))
          (is (true? (get-in db [::fixture/context-menu :open?])))
          (is (some? (.getByTestId ^js (queries world)
                                   "context-menu")))))
      (action (wait-ms wait-ms-value))
      (testing "wait-ms logs its wait duration"
        (let [log @(:log world)]
          (is (some #(= (str "Wait: " wait-ms-value "ms") %) log)))))))

(defantei
  fixture-queries-test
  {:root fixture/root}
  (testing "query helpers can locate every hook in the fixture"
    (testing "synchronous query helpers"
      (is (some? (q/query-by-role world :button {:name "Add Task"})))
      (is (nil? (q/query-by-role world :button {:name "Missing"})))
      (is (some? (q/by-label world "Task Name")))
      (is (nil? (q/query-by-label world "Unknown field")))
      (is (some? (q/by-placeholder world "Search tasks")))
      (is (nil? (q/query-by-placeholder world "Nope")))
      (is (some? (q/by-test-id world "task-count")))
      (is (nil? (q/query-by-test-id world "absent-id")))
      (is (some? (q/query-by-text world "Add your first task")))
      (is (nil? (q/query-by-text world "Ghost text")))
      (is (true? (q/element-exists? world
                                    q/query-by-role
                                    :button
                                    {:name "Open Details"})))
      (is (false? (q/element-exists? world
                                     q/query-by-role
                                     :button
                                     {:name "Nonexistent"})))
      (is (nil? (q/query-dialog world))))
    ;; Stage data for deeper queries
    (action (type-text (by-label world "Task Name") "Query Task"))
    (action (click (by-test-id world "add-task-button")))
    (testing "CSS selector helpers"
      (-> (js/Promise.all
           #js [(q/by-selector world ".task-item")
                (q/all-by-selector world ".task-item")])
          (.then (fn [results]
                   (let [first-task (aget results 0)
                         all-tasks (aget results 1)]
                     (is (= "Query Task (normal)" (.-textContent first-task)))
                     (is (= 1 (.-length all-tasks))))))))
    (testing "async text helper"
      (-> (q/by-text world "Query Task (normal)")
          (.then (fn [el]
                   (is (= "Query Task (normal)" (.-textContent el)))))))
    (testing "button-by-text helper"
      (-> (q/button-by-text world "Add Task")
          (.then (fn [btn] (is (= "BUTTON" (.-tagName btn)))))))
    (testing "query-button-by-text returns nil for missing labels"
      (is (nil? (q/query-button-by-text world "Ghost action"))))
    (testing "by-role locates list items"
      (-> (q/by-role world :listitem)
          (.then (fn [el]
                   (is (= "Query Task (normal)" (.-textContent el)))))))
    (action (click (by-test-id world "open-dialog-button")))
    (testing "find-by-role finds the dialog"
      (-> (q/find-by-role world :dialog {:name "Task details"})
          (.then (fn [dialog-el]
                   (is (= "Task details"
                          (.getAttribute dialog-el "aria-label")))))))
    (testing "dialog helper resolves the element"
      (-> (q/dialog world)
          (.then (fn [dialog-el]
                   (is (some?
                         (.querySelector
                           dialog-el
                           "[data-testid=\"dialog-message\"]")))))))
    (testing "find-by-text locates dialog content"
      (-> (q/find-by-text world "Task details ready")
          (.then (fn [node]
                   (is (= "Task details ready"
                          (.-textContent node)))))))
    (action (right-click (by-test-id world "context-target")))
    (testing "find-by-text works for the context menu"
      (-> (q/find-by-text world "Context menu open")
          (.then (fn [node]
                   (is (= "Context menu open" (.-textContent node)))))))
    (testing "find-by-selector locates context menu by attribute"
      (-> (q/find-by-selector world "[data-context=\"menu\"]")
          (.then (fn [menu]
                   (is (= "menu" (.getAttribute menu "role")))))))
    (testing "query-dialog returns the already open dialog"
      (is (some? (q/query-dialog world))))
    (testing "find-by-text works for static headings as well"
      (-> (q/find-by-text world "Fixture Playground")
          (.then (fn [heading]
                   (is (= "Fixture Playground"
                          (.-textContent heading)))))))))
