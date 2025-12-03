(ns antei.minimal-test
  (:require [antei.fixture.app :as fixture]
            [antei.macros :refer-macros [defantei]]
            [antei.dsl :refer-macros [action check]]
            [antei.actions :refer [click]]
            [antei.assertions :refer [present?]]
            [cljs.test :refer [testing]]))

(defantei minimal-action-test
  {:root fixture/root}
  (testing "single click action"
    (action (click "add-task-button"))))
