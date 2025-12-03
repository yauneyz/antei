(ns antei.fixture.app
  "Small interconnected re-frame app used as a test fixture.

   The component intentionally exposes many interaction hooks so
   the action and query helpers can be exercised end-to-end."
  (:require [clojure.string :as str]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def default-db
  {::form {:title "" :notes "" :priority "normal"}
   ::tasks []
   ::urgent? false
   ::search ""
   ::tooltip-visible? false
   ::context-menu {:open? false}
   ::dialog {:open? false :message ""}
   ::double-count 0
   ::last-key nil
   ::shortcuts {:enter false :escape false :text ""}
   ::focus {:active nil :last-blur nil}
   ::next-id 0})

(defn- ensure [db key]
  (get db key (get default-db key)))

;; =============================================================================
;; Events
;; =============================================================================

(rf/reg-event-db
 ::initialize
 (fn [_ _] default-db))

(rf/reg-event-db
 ::set-form-field
 (fn [db [_ field value]]
   (assoc-in db [::form field] value)))

(rf/reg-event-db
 ::set-urgent
 (fn [db [_ checked?]]
   (assoc db ::urgent? (boolean checked?))))

(rf/reg-event-db
 ::set-search
 (fn [db [_ value]]
   (assoc db ::search value)))

(rf/reg-event-db
 ::set-shortcut-text
 (fn [db [_ value]]
   (assoc-in db [::shortcuts :text] value)))

(rf/reg-event-db
 ::record-focus
 (fn [db [_ field]]
   (assoc-in db [::focus :active] field)))

(rf/reg-event-db
 ::record-blur
 (fn [db [_ field]]
   (assoc-in db [::focus :last-blur] field)))

(rf/reg-event-db
 ::record-hover
 (fn [db [_ hovering?]]
   (assoc db ::tooltip-visible? hovering?)))

(rf/reg-event-db
 ::increment-double
 (fn [db _]
   (update db ::double-count (fnil inc 0))))

(rf/reg-event-db
 ::set-context-menu-open
 (fn [db [_ open?]]
   (assoc-in db [::context-menu :open?] open?)))

(rf/reg-event-db
 ::record-key
 (fn [db [_ key]]
   (assoc db ::last-key key)))

(rf/reg-event-db
 ::mark-enter
 (fn [db _]
   (assoc-in db [::shortcuts :enter] true)))

(rf/reg-event-db
 ::mark-escape
 (fn [db _]
   (-> db
       (assoc-in [::shortcuts :escape] true)
       (assoc-in [::dialog :open?] false))))

(rf/reg-event-db
 ::open-dialog
 (fn [db [_ message]]
   (assoc db ::dialog {:open? true :message message})))

(rf/reg-event-db
 ::close-dialog
 (fn [db _]
   (assoc-in db [::dialog :open?] false)))

(rf/reg-event-db
 ::add-task
 (fn [db _]
   (let [title (get-in db [::form :title] "")
         trimmed (str/trim title)]
     (if (str/blank? trimmed)
       db
       (let [current-id (or (::next-id db) 0)
             next-id (inc current-id)
             task {:id next-id
                   :title trimmed
                   :priority (get-in db [::form :priority] "normal")
                   :urgent? (::urgent? db)}]
         (-> db
             (assoc ::next-id next-id)
             (update ::tasks conj task)
             (assoc-in [::form :title] "")
             (assoc-in [::dialog :message] (str trimmed " captured"))))))))

;; =============================================================================
;; Subscriptions
;; =============================================================================

(rf/reg-sub ::form (fn [db _] (ensure db ::form)))
(rf/reg-sub ::tasks (fn [db _] (ensure db ::tasks)))
(rf/reg-sub ::urgent? (fn [db _] (boolean (get db ::urgent?))))
(rf/reg-sub ::search (fn [db _] (get db ::search "")))
(rf/reg-sub ::tooltip-visible? (fn [db _] (boolean (get db ::tooltip-visible?))))
(rf/reg-sub ::context-menu-open? (fn [db _] (get-in (ensure db ::context-menu) [:open?] false)))
(rf/reg-sub ::dialog (fn [db _] (ensure db ::dialog)))
(rf/reg-sub ::double-count (fn [db _] (get db ::double-count 0)))
(rf/reg-sub ::shortcuts (fn [db _] (ensure db ::shortcuts)))
(rf/reg-sub ::last-key (fn [db _] (get db ::last-key)))
(rf/reg-sub ::focus-state (fn [db _] (ensure db ::focus)))

;; =============================================================================
;; Component
;; =============================================================================

(defn- fixture-layout
  [{:keys [form tasks urgent? search tooltip? context-open? dialog double-count shortcuts last-key focus-info]}]
  [:div {:class "fixture-app" :data-testid "fixture-root"}
   [:h1 "Fixture Playground"]

   [:section {:aria-label "Task form"}
    [:label {:for "task-name-input"} "Task Name"]
    [:input {:id "task-name-input"
             :data-testid "task-name-input"
             :value (:title form)
             :placeholder "Give the task a title"
             :on-change #(rf/dispatch [::set-form-field :title (.. % -target -value)])
             :on-input #(rf/dispatch [::set-form-field :title (.. % -target -value)])
             :on-focus #(rf/dispatch [::record-focus :task-name])
             :on-blur #(rf/dispatch [::record-blur :task-name])}]

    [:label {:for "notes-field"} "Notes"]
    [:textarea {:id "notes-field"
                :data-testid "note-field"
                :value (:notes form)
                :on-change #(rf/dispatch [::set-form-field :notes (.. % -target -value)])
                :on-input #(rf/dispatch [::set-form-field :notes (.. % -target -value)])
                :on-focus #(rf/dispatch [::record-focus :note-field])
                :on-blur #(rf/dispatch [::record-blur :note-field])}]

    [:label {:for "priority-select"} "Priority"]
    [:select {:id "priority-select"
              :data-testid "priority-select"
              :value (:priority form)
              :on-change #(rf/dispatch [::set-form-field :priority (.. % -target -value)])}
     [:option {:value "low"} "Low"]
     [:option {:value "normal"} "Normal"]
     [:option {:value "high"} "High"]]

    [:label {:for "urgent-toggle"} "Mark urgent"]
    [:input {:id "urgent-toggle"
             :data-testid "urgent-checkbox"
             :type "checkbox"
             :checked urgent?
             :on-change #(rf/dispatch [::set-urgent (.. % -target -checked)])}]

    [:label {:for "search-input"} "Search"]
    [:input {:id "search-input"
             :data-testid "search-input"
             :placeholder "Search tasks"
             :value search
             :on-change #(rf/dispatch [::set-search (.. % -target -value)])
             :on-input #(rf/dispatch [::set-search (.. % -target -value)])
             :on-focus #(rf/dispatch [::record-focus :search])
             :on-blur #(rf/dispatch [::record-blur :search])}]

    [:label {:for "shortcut-input"} "Keyboard shortcuts"]
    [:input {:id "shortcut-input"
             :data-testid "shortcut-input"
             :value (get shortcuts :text "")
             :on-change #(rf/dispatch [::set-shortcut-text (.. % -target -value)])
             :on-focus #(rf/dispatch [::record-focus :shortcuts])
             :on-blur #(rf/dispatch [::record-blur :shortcuts])
             :on-key-down (fn [e]
                            (let [key (.-key e)]
                              (rf/dispatch [::record-key key])
                              (case key
                                "Enter" (rf/dispatch [::mark-enter])
                                "Escape" (rf/dispatch [::mark-escape])
                                nil)))}]

    [:div {:class "shortcut-results"}
     [:p {:data-testid "last-key"}
      (str "Last key: " (or last-key "none"))]
     (when (:enter shortcuts)
       [:p {:data-testid "enter-result"} "Submitted via Enter"])
     (when (:escape shortcuts)
       [:p {:data-testid "escape-result"} "Closed with Escape"])]

    [:div {:data-testid "form-preview"}
     [:p {:data-testid "priority-display"} (str "Priority: " (:priority form))]
     [:p {:data-testid "urgent-indicator"} (if urgent? "Urgent" "Calm")]
     [:p {:data-testid "notes-preview"} (str "Notes: " (or (:notes form) ""))]
     [:p {:data-testid "search-query"}
      (str "Searching for: " (if (seq search) search "nothing"))]]

    [:button {:type "button"
              :data-testid "add-task-button"
              :on-click #(rf/dispatch [::add-task])}
     "Add Task"]
    [:button {:type "button"
              :data-testid "open-dialog-button"
              :on-click #(rf/dispatch [::open-dialog "Task details ready"])}
     "Open Details"]]

   [:section {:aria-label "Tasks"}
    [:div {:data-testid "task-count"}
     (str "Tasks: " (count tasks))]
    (if (seq tasks)
      [:ul {:class "task-list" :aria-label "Task list"}
       (for [{:keys [id title priority]} tasks]
         ^{:key id}
         [:li {:class "task-item"
               :role "listitem"
               :data-testid (str "task-" id)}
          (str title " (" priority ")")])]
      [:p {:data-testid "empty-state"} "Add your first task"])]

   [:section {:class "interaction-space"}
    [:div {:data-testid "hover-target"
           :on-mouse-enter #(rf/dispatch [::record-hover true])
           :on-mouse-leave #(rf/dispatch [::record-hover false])}
     "Hover interaction"]
    (when tooltip?
      [:div {:data-testid "hover-preview"}
       (str "Preview: " (if (seq (:title form))
                          (:title form)
                          "nothing yet"))])

    [:div {:data-testid "double-target"
           :tabIndex 0
           :on-double-click #(rf/dispatch [::increment-double])}
     "Double click me"]
    [:div {:data-testid "double-count"}
     (str "Double events: " double-count)]

    [:div {:data-testid "context-target"
           :tabIndex 0
           :on-pointer-down (fn [e]
                              (when (= 2 (.-buttons e))
                                (rf/dispatch [::set-context-menu-open true])))
           :on-mouse-down (fn [e]
                            (when (= 2 (.-button e))
                              (rf/dispatch [::set-context-menu-open true])))
           :on-context-menu (fn [e]
                              (.preventDefault e)
                              (rf/dispatch [::set-context-menu-open true]))}
     "Right click zone"]
    (when context-open?
      [:div {:role "menu"
             :data-context "menu"
             :data-testid "context-menu"}
       "Context menu open"])]

   (when (:open? dialog)
     [:div {:role "dialog"
            :aria-label "Task details"
            :data-testid "task-dialog"
            :tab-index -1
            :ref (fn [el] (when el (.focus el)))
            :on-key-down (fn [e]
                           (when (= "Escape" (.-key e))
                             (rf/dispatch [::close-dialog])))}
      [:p {:data-testid "dialog-message"} (:message dialog)]
      [:button {:type "button"
                :on-click #(rf/dispatch [::close-dialog])}
       "Dismiss"]])

   (let [active (get-in focus-info [:active])
         blur (get-in focus-info [:last-blur])]
     [:p {:data-testid "focus-info"}
      (str "Focus: " (or (some-> active name) "none")
           " | Blur: " (or (some-> blur name) "none"))])
   ])

(defn root []
  (r/create-class
   {:component-did-mount #(rf/dispatch-sync [::initialize])
    :reagent-render
    (fn []
      (let [state {:form @(rf/subscribe [::form])
                   :tasks @(rf/subscribe [::tasks])
                   :urgent? @(rf/subscribe [::urgent?])
                   :search @(rf/subscribe [::search])
                   :tooltip? @(rf/subscribe [::tooltip-visible?])
                   :context-open? @(rf/subscribe [::context-menu-open?])
                   :dialog @(rf/subscribe [::dialog])
                   :double-count @(rf/subscribe [::double-count])
                   :shortcuts @(rf/subscribe [::shortcuts])
                   :last-key @(rf/subscribe [::last-key])
                   :focus-info @(rf/subscribe [::focus-state])}]
        (fixture-layout state)))}))
