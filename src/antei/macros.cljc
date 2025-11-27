(ns antei.macros
  "Macros for integration testing UI components."
  (:require [clojure.string :as str]
            [day8.re-frame.test :as rf-test]))

(defmacro defantei
  "Define a UI integration test with re-frame synchronization.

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
           (rf-test/run-test-sync
             (do ~@body))
           (finally
             (antei.driver/cleanup-world! ~'world)))))))

(defmacro defantei-async
  "Define an async UI integration test (for tests with promises/async operations).

   Wraps body in run-test-sync to ensure re-frame events/subscriptions are fully
   processed before assertions run."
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

           ;; Wrap in run-test-sync to ensure re-frame events complete
           ;; before queries run
           (rf-test/run-test-sync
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
                          (throw e#)))))))))))

(defmacro is-present
  "Assert that an element is present in the DOM."
  [element msg]
  `(cljs.test/is ~element ~msg))

(defmacro is-absent
  "Assert that an element is NOT present in the DOM."
  [element msg]
  `(cljs.test/is (not ~element) ~msg))
