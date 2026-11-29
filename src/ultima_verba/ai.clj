(ns ultima-verba.ai
  (:require [clj-http.client :as http]
            [clojure.string]
            [cheshire.core :as json]))

(def api-url
  "http://localhost:1234/v1/chat/completions")

(def model-id "qwen/qwen3-4b-2507")

(defn generate-case []
  (let [prompt
        (str
          "Make a original detectiv misterz case for mulltiplayer games ultima verba. "
          "All text will be on english. "
          "I need to return me only a valid JSON object with title(str), "
          "description(string, clues(array of 5 str), "
          "suspect(arry of 3 string (it will be funy to name have difrent nacionality)), "
          "solution (string explaining the culprit)."
          "All clues must be logically consistent and we dont need to have markdown")

        response
        (http/post
          api-url
          {:content-type :json
           :accept :json
           :socket-timeout 120000
           :body
           (json/generate-string
             {:model model-id
              :messages
              [{:role "system"
                :content
                "You are an English-language mystery game designer. Return valid JSON only."}
               {:role "user"
                :content prompt}]
              :temperature 0.5
              :max_tokens 1500
              :stream false})})

        body
        (json/parse-string (:body response) true)

        content
        (get-in body [:choices 0 :message :content])

        generated
        (json/parse-string content true)]

    (when-not
      (and
        (string? (:title generated))
        (string? (:description generated))
        (vector? (:clues generated))
        (= 5 (count (:clues generated)))
        (every? string? (:clues generated))
        (vector? (:suspect generated))
        (= 3 (count (:suspect generated)))
        (every? string? (:suspect generated))
        (string? (:solution generated)))

      (throw
        (ex-info
          "Invalid AI case format"
          {:generated generated})))

    (assoc generated
      :id (str (java.util.UUID/randomUUID)))))


(defn new-clue [detective-case known-clues action]
  (let [prompt
        (str
          "This is a detective case for the game Ultima Verba.\n"
          "Title: " (:title detective-case) "\n"
          "Description: " (:description detective-case) "\n"
          "Suspects: " (clojure.string/join ", " (:suspect detective-case)) "\n"
          "Secret solution: " (:solution detective-case) "\n"
          "Clues the players already know: " (clojure.string/join " | " known-clues) "\n"
          "A player decided to: " action "\n"
          "Write one new short clue in English that the player finds. "
          "Do not change the culprit. Do not contradict the known clues. "
          "Do not say who the culprit is. "
          "Return only valid JSON like {\"clue\": \"text of the clue\"}")

        response
        (http/post
          api-url
          {:content-type :json
           :accept :json
           :socket-timeout 120000
           :body
           (json/generate-string
             {:model model-id
              :messages
              [{:role "system"
                :content "You are an English-language mystery game designer. Return valid JSON only."}
               {:role "user"
                :content prompt}]
              :temperature 0.5
              :max_tokens 300
              :stream false})})

        body (json/parse-string (:body response) true)
        content (get-in body [:choices 0 :message :content])
        result (json/parse-string content true)]

    (if (string? (:clue result))
      (:clue result)
      (throw (ex-info "Invalid AI clue format" {:result result})))))
