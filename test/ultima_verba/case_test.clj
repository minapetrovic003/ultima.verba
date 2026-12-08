(ns ultima-verba.case-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.case-file :as case-file]))

(fact "All detective cases are available"
      (count (case-file/get-case-titles)) => 4)

(fact "A case can be found by its ID"
      (:title (case-file/find-case 1)) => "The Missing Necklace"
      (:title (case-file/find-case 2)) => "The Library Mystery - Missing book"
      (:title (case-file/find-case 3)) => "The Last Letter"
      (:title (case-file/find-case 4)) => "Midnight at Blackwood Manor")

(fact "An unknown case can not be found"
      (case-file/find-case 99) => nil)

(fact "Case titles can be retrieved"
      (first (case-file/get-case-titles)) => "The Missing Necklace")

(fact "Clues can be retrieved from a case"
      (let [selected-case (case-file/find-case 1)]
        (count (:clues selected-case)) => 3
        (first (:clues selected-case)) => "The window was open"))