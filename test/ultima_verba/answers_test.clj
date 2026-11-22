(ns ultima-verba.answers-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.answers :as answers]))

(def correct
  {:culprit "Clara Finch"
   :time "22:30"
   :location "Library"
   :key-clue :g1
   :false-statement :s1})

(def wrong
  {:culprit "Thomas Reed"
   :time "22:15"
   :location "Library"
   :key-clue :w1
   :false-statement :s5})

(fact "The case is loaded only when it is needed"
      (:title @answers/blackwood-case) => "Midnight at Blackwood Manor"
      (realized? answers/blackwood-case) => true)

(fact "Every player gets an empty answer box"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])]
        (keys boxes) => ["Alex" "Ana"]
        (answers/all-submitted? boxes) => false
        (answers/waiting-for boxes) => ["Alex" "Ana"]))

(fact "Answers must have one of the offered options"
      (answers/valid-answers? correct) => true
      (answers/valid-answers? wrong) => true
      (answers/valid-answers? (assoc correct :culprit "Nobody")) => false
      (answers/valid-answers? {:culprit "Clara Finch"}) => false)

(fact "A player can send answers only once"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])]
        (answers/submit-answers! boxes "Alex" correct) => true
        (answers/submit-answers! boxes "Alex" wrong) => false
        @(get boxes "Alex") => correct))

(fact "Wrong answers or unknown players are not accepted"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])]
        (answers/submit-answers! boxes "Unknown" correct) => false
        (answers/submit-answers! boxes "Ana" {:culprit "Nobody"}) => false
        (answers/submitted-players boxes) => []))

(fact "It is known who has sent the answers"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])]
        (answers/submit-answers! boxes "Ana" correct)
        (answers/submitted-players boxes) => ["Ana"]
        (answers/waiting-for boxes) => ["Alex"]))

(fact "Answers are collected only when everyone has sent them"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])
            result (answers/collect-answers boxes)]
        (answers/submit-answers! boxes "Alex" correct)
        (deref result 100 :not-ready) => :not-ready
        (answers/submit-answers! boxes "Ana" wrong)
        (deref result 1000 :not-ready) => {"Alex" correct "Ana" wrong}
        (answers/all-submitted? boxes) => true))

(fact "Correct answers are counted for every player"
      (let [boxes (answers/make-answer-boxes ["Alex" "Ana"])]
        (answers/submit-answers! boxes "Alex" correct)
        (answers/submit-answers! boxes "Ana" wrong)
        (answers/count-correct correct) => 5
        (answers/count-correct wrong) => 1
        (deref (answers/correct-counts boxes) 1000 :not-ready)
        => {"Alex" 5 "Ana" 1}))
