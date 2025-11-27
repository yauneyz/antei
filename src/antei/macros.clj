(ns antei.macros
  "Macros for integration testing UI components."
  (:require [clojure.string :as str]))

(defmacro deftest-ui-sync
  "Define a synchronous UI integration test.

   Options:
   - :db-path   - Path to EDN fixture file (relative to test/integration/fixtures/)
   - :root      - Root component to render (default: app.components.Frame/Frame)
   - :timeout   - Test timeout in ms (default: 5000)"
  [test-name options & body]
  (let [db-path (:db-path options)
        root (or (:root options) 'app.components.Frame/Frame)
        timeout (or (:timeout options) 5000)]
    `(cljs.test/deftest ~(with-meta test-name {:ui true})
       (let [_# (antei.rf-interceptor/clear-log!)

             initial-db# ~(when db-path
                            `(let [fs# (js/require "fs")
                                   path# (js/require "path")
                                   file-path# (.resolve path#
                                                       (js/process.cwd)
                                                       "test/integration/fixtures"
                                                       ~db-path)
                                   edn-str# (.readFileSync fs# file-path# "utf-8")
                                   parsed# (cljs.reader/read-string edn-str#)]
                               parsed#))

             ~'world (-> (antei.driver/create-world ~root (or initial-db# {}))
                        (antei.rf-interceptor/attach-to-world!))]

         (try
           (day8.re-frame.test/run-test-sync
             (do ~@body))
           (finally
             (antei.driver/cleanup-world! ~'world)))))))

(defmacro deftest-ui-async
  "Define an async UI integration test (for tests with promises/async operations).

   Same as deftest-ui but body can return promises."
  [test-name options & body]
  (let [db-path (:db-path options)
        root (or (:root options) 'app.components.Frame/Frame)
        timeout (or (:timeout options) 5000)]
    `(cljs.test/deftest ~(with-meta test-name {:ui true})
       (cljs.test/async done#
         (let [_# (antei.rf-interceptor/clear-log!)

               initial-db# ~(when db-path
                              `(let [fs# (js/require "fs")
                                     path# (js/require "path")
                                     file-path# (.resolve path#
                                                         (js/process.cwd)
                                                         "test/integration/fixtures"
                                                         ~db-path)
                                     edn-str# (.readFileSync fs# file-path# "utf-8")
                                     parsed# (cljs.reader/read-string edn-str#)]
                                 parsed#))

               ~'world (-> (antei.driver/create-world ~root (or initial-db# {}))
                          (antei.rf-interceptor/attach-to-world!))]

           ;; Execute the test body directly (returns a promise chain from ->world)
           ;; Don't use run-test-sync - it's for synchronous re-frame tests only
           ;; and doesn't properly return/await promises
           (-> (do ~@body)
               (.then (fn [result#]
                       (antei.driver/cleanup-world! ~'world)
                       (done#)
                       result#))
               (.catch (fn [e#]
                        (let [formatted-error# (antei.driver/format-error e#)]
                          (js/console.error formatted-error#)
                          (antei.driver/cleanup-world! ~'world)
                          (done#)
                          (throw e#))))))))))

(defmacro is-present
  "Assert that an element is present in the DOM."
  [element msg]
  `(cljs.test/is ~element ~msg))

(defmacro is-absent
  "Assert that an element is NOT present in the DOM."
  [element msg]
  `(cljs.test/is (not ~element) ~msg))
