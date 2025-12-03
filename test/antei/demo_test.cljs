(ns antei.demo-test
  (:require [antei.fixture.app :as fixture]
            [antei.macros :refer-macros [defantei]]
            [antei.dsl :refer-macros [action check tap]]
            [antei.actions :refer [type-text click fill-input click-and-type
                                   check-checkbox uncheck-checkbox select-option
                                   hover unhover double-click right-click
                                   press-enter press-escape press-key
                                   focus-element blur-element]]
            [antei.assertions :refer [present? has-text? has-exact-text? checked?
                                      unchecked? count= count> visible? absent?]]
            [cljs.test :refer [is testing]]))

(defantei smoke-test
  {:root fixture/root}
  (testing "fixture app renders successfully"
    (check (present? "task-name-input"))
    (check (present? "add-task-button"))))

(defantei form-input-test
  {:root fixture/root}
  (testing "form inputs work correctly"
    (testing "typing into task name input"
      (action (type-text "task-name-input" "Buy groceries"))
      (check (has-text? "task-name-input" "Buy groceries")))

    (testing "typing into notes field"
      (action (click-and-type "note-field" "Don't forget milk"))
      (check (has-text? "note-field" "Don't forget milk")))

    (testing "selecting priority"
      (action (select-option "priority-select" "high"))
      (check (has-text? "priority-select" "high")))

    (testing "checking urgent checkbox"
      (check (unchecked? "urgent-checkbox"))
      (action (check-checkbox "urgent-checkbox"))
      (check (checked? "urgent-checkbox")))

    (testing "unchecking urgent checkbox"
      (action (uncheck-checkbox "urgent-checkbox"))
      (check (unchecked? "urgent-checkbox")))))

(defantei task-management-test
  {:root fixture/root}
  (testing "task management functionality"
    (testing "initially shows empty state"
      (check (present? "empty-state"))
      (check (has-text? "empty-state" "Add your first task")))

    (testing "task count shows 0"
      (check (has-text? "task-count" "0")))

    (testing "adding first task"
      (action (type-text "task-name-input" "First task"))
      (action (click "add-task-button"))
      (check (has-text? "task-count" "1")))

    (testing "adding second task"
      (action (fill-input "task-name-input" "Second task"))
      (action (click "add-task-button"))
      (check (has-text? "task-count" "2")))))

(defantei search-test
  {:root fixture/root}
  (testing "search functionality"
    (testing "typing in search input"
      (action (type-text "search-input" "groceries"))
      (check (has-text? "search-input" "groceries")))

    (testing "clearing and typing new search"
      (action (fill-input "search-input" "homework"))
      (check (has-text? "search-input" "homework")))))

(defantei hover-test
  {:root fixture/root}
  (testing "hover interactions"
    (testing "hovering shows preview"
      (action (hover "hover-target"))
      (check (present? "hover-preview"))
      (check (has-text? "hover-preview" "Preview:")))

    (testing "unhovering hides preview"
      (action (unhover "hover-target"))
      (check (absent? "hover-preview")))))

(defantei double-click-test
  {:root fixture/root}
  (testing "double-click interactions"
    (testing "initial count is 0"
      (check (has-text? "double-count" "0")))

    (testing "double-clicking increments counter"
      (action (double-click "double-target"))
      (check (has-text? "double-count" "1")))

    (testing "double-clicking again increments further"
      (action (double-click "double-target"))
      (check (has-text? "double-count" "2")))))

(defantei context-menu-test
  {:root fixture/root}
  (testing "right-click context menu"
    (testing "right-clicking shows context menu"
      (action (right-click "context-target"))
      (check (present? "context-menu"))
      (check (has-text? "context-menu" "Context menu open")))))

(defantei dialog-test
  {:root fixture/root}
  (testing "dialog functionality"
    (testing "clicking button opens dialog"
      (action (click "open-dialog-button"))
      (check (present? "task-dialog")))

    (testing "dialog shows message"
      (check (has-text? "dialog-message" "Task details ready")))

    (testing "pressing escape closes dialog"
      (action (press-escape))
      (check (absent? "task-dialog")))))

(defantei keyboard-shortcuts-test
  {:root fixture/root}
  (testing "keyboard shortcuts"
    (testing "pressing Enter in shortcut field"
      (action (click "shortcut-input"))
      (action (press-enter))
      (check (present? "enter-result"))
      (check (has-text? "enter-result" "Submitted via Enter")))

    (testing "pressing Escape"
      (action (press-escape))
      (check (present? "escape-result"))
      (check (has-text? "escape-result" "Closed with Escape")))

    (testing "pressing various keys updates last key"
      (action (press-key "a"))
      (check (has-text? "last-key" "a"))
      (action (press-key "ArrowDown"))
      (check (has-text? "last-key" "ArrowDown")))))

(defantei focus-management-test
  {:root fixture/root}
  (testing "focus and blur tracking"
    (testing "focusing on task name input"
      (action (focus-element "task-name-input"))
      (check (has-text? "focus-info" "task-name")))

    (testing "focusing on notes field"
      (action (focus-element "note-field"))
      (check (has-text? "focus-info" "note-field")))

    (testing "blurring notes field"
      (action (blur-element "note-field"))
      (check (has-text? "focus-info" "note-field")))))
