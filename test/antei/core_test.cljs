(ns antei.core-test
  "Unit tests for antei core functionality."
  (:require [cljs.test :refer-macros [deftest is testing]]))

(deftest basic-sanity-test
  (testing "Basic sanity check"
    (is (= 1 1))
    (is (= "antei" "antei"))))

(deftest simple-assertion-test
  (testing "Simple assertions work"
    (is true "True should be true")
    (is (not false) "False should be false")
    (is (= (+ 1 2) 3) "Math should work")))
