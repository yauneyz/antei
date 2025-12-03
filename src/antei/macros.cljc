(ns antei.macros
  "Macros for integration testing UI components.")

(defn- action-or-check? [form]
  "Check if a form is an action or check call."
  (and (seq? form)
       (symbol? (first form))
       (contains? #{'action 'check} (first form))))

(defn- testing-block? [form]
  "Check if a form is a testing block."
  (and (seq? form)
       (symbol? (first form))
       (= 'testing (first form))))

(defn- let-block? [form]
  "Check if a form is a let block."
  (and (seq? form)
       (symbol? (first form))
       (= 'let (first form))))

(declare transform-body)

(defn- transform-form
  "Transform a single form according to the auto-threading rules."
  [form]
  (cond
    ;; action and check: keep as-is
    (action-or-check? form)
    form

    ;; testing blocks: wrap with tap and recursively transform body
    (testing-block? form)
    (let [[_ desc & body] form
          threaded-body (transform-body body)]
      (list 'antei.dsl/tap
            (list 'testing desc threaded-body)))

    ;; let blocks: wrap with tap and recursively transform body
    (let-block? form)
    (let [[_ bindings & body] form
          threaded-body (transform-body body)]
      (list 'antei.dsl/tap
            (list 'let bindings threaded-body)))

    ;; everything else: wrap with tap for side effects
    :else
    (list 'antei.dsl/tap form)))

(defn- transform-body
  "Transform the body forms to auto-thread world through them.
   Manually inline what ->world does to avoid macro expansion issues."
  [body]
  (let [transformed-forms (map transform-form body)
        initial '(antei.dsl/realize world)]
    (reduce (fn [acc step]
              (if (and (seq? step)
                       (or (= 'action (first step))
                           (= 'check (first step))))
                ;; For action/check, thread world through
                (list* (first step) acc (rest step))
                ;; For other forms (tap), just chain
                (if (seq? step)
                  (list* (first step) acc (rest step))
                  (list step acc))))
            initial
            transformed-forms)))

(defmacro defantei
  "Define a UI integration test with re-frame synchronization.

   Options:
   - :db-path   - Path to EDN fixture file (relative to test/integration/fixtures/)
   - :root      - Root component to render (default: app.components.Frame/Frame)
   - :timeout   - Test timeout in ms (default: 5000)

   The macro automatically handles async operations through event tracking.
   Actions are monitored for re-frame event dispatches, and the test only
   proceeds after all events (including cascading events) have been processed."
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

           ;; The action macro handles event tracking and stabilization
           ;; Events are tracked and must complete before stabilize! runs
           ;; Body is automatically transformed to thread world through actions/checks
           (-> ~(transform-body body)
               (antei.dsl/->promise)
               (.then (fn [result#]
                       (antei.driver/cleanup-world! ~'world)
                       (done#)
                       result#))
               (.catch (fn [e#]
                        (let [formatted-error# (antei.driver/format-error e#)]
                          (js/console.error formatted-error#)
                          (cljs.test/is false (str "Test failed: " (.-message e#)))
                          (antei.driver/cleanup-world! ~'world)
                          (done#))))))))))

(defmacro is-present
  "Assert that an element is present in the DOM."
  [element msg]
  `(cljs.test/is ~element ~msg))

(defmacro is-absent
  "Assert that an element is NOT present in the DOM."
  [element msg]
  `(cljs.test/is (not ~element) ~msg))
