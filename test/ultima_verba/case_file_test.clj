(ns ultima-verba.case-file-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.case-file :as case-file]))

(def blackwood (case-file/load-case "blackwood.edn"))

(fact "A case can be loaded from an EDN file"
      (:id blackwood) => 4
      (:title blackwood) => "Midnight at Blackwood Manor")

(fact "A missing file returns nil"
      (case-file/load-case "unknown.edn") => nil)

(fact "The Blackwood case is valid"
      (case-file/has-all-keys? blackwood) => true
      (case-file/contradictions-valid? blackwood) => true
      (case-file/solution-valid? blackwood) => true
      (case-file/valid-case? blackwood) => true)

(fact "A case without all keys is not valid"
      (case-file/valid-case? {:id 1 :title "Test"}) => false
      (case-file/valid-case? nil) => false)

(fact "A contradiction with an unknown claim is not valid"
      (case-file/contradictions-valid?
        (assoc blackwood :contradictions [[:s1 :s99]])) => false)

(fact "A solution that is not one of the options is not valid"
      (case-file/solution-valid?
        (assoc-in blackwood [:solution :culprit] "Unknown person")) => false)

(fact "Claims and clues can be found by id"
      (:person (case-file/find-claim blackwood :s1)) => "Clara Finch"
      (case-file/find-claim blackwood :s99) => nil
      (:text (case-file/find-clue blackwood :g1))
      => "At 22:30 you saw someone in a green dress entering the library."
      (count (case-file/all-clues blackwood)) => 10)

(fact "The public case does not show the solution"
      (let [public (case-file/public-case blackwood)]
        (:title public) => "Midnight at Blackwood Manor"
        (contains? public :solution) => false
        (contains? public :roles) => false
        (contains? public :contradictions) => false
        (contains? public :explanation) => false))

(fact "Five players get one role each"
      (let [parts (case-file/split-roles blackwood 5)]
        (count parts) => 5
        (:roles (first parts)) => ["The Witness"]
        (count (:clues (first parts))) => 2))

(fact "Two players get all roles between them"
      (let [parts (case-file/split-roles blackwood 2)]
        (:roles (first parts)) => ["The Witness" "The Assistant" "The Archivist"]
        (:roles (second parts)) => ["The Guard" "The Investigator"]
        (+ (count (:clues (first parts)))
           (count (:clues (second parts)))) => 10))

(fact "Role names can be listed"
      (count (case-file/role-names blackwood)) => 5
      (first (case-file/role-names blackwood)) => "The Witness")

(fact "Maximum points are the sum of all questions"
      (case-file/max-points blackwood) => 90)

(fact "Answers can be checked"
      (case-file/correct-answer? blackwood :culprit "Clara Finch") => true
      (case-file/correct-answer? blackwood :culprit "Thomas Reed") => false
      (case-file/correct-answer? blackwood :key-clue :g1) => true
      (case-file/correct-answer? blackwood :time "22:15") => false)
