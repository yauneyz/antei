(ns antei.bootstrap
  "Bootstrap file to initialize test environment before any tests run.

   Sets up JSDOM and loads all event handlers and subscriptions."
  (:require [antei.driver :as driver]
            [antei.rf-interceptor :as rf-log]
            [app.utils :as utils]
            [app.events.aggregator]
            [app.subs.aggregator]))

;; Setup JSDOM before anything else
(driver/setup-jsdom!)

;; Silence noisy third-party warnings that make the test logs hard to scan
(utils/suppress-warnings)

;; Install re-frame event logging interceptor
(rf-log/install!)

(js/console.log "Bootstrap loaded - event handlers and subscriptions initialized")
(js/console.log "Document available:" (exists? js/document))
(js/console.log "Window available:" (exists? js/window))
