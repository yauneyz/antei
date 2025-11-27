(ns antei.core)

(defmacro antei [test-name & body]
  `(cljs.test/deftest ~test-name
     (println "LUGIA")
     ~@body))
