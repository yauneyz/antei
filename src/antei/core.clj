(ns antei.core
  (:require ["@testing-library/react"  :refer [render screen fire-event]]))



(defmacro antei [test-name options & body]
  (let [root (or (:root options) 'app.components.Frame/Frame)])
  `(cljs.test/deftest ~test-name
     (println "LUGIA")
     ~@body))
