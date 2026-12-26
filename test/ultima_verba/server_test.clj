(ns ultima-verba.server-test
  (:require [midje.sweet :refer [fact =>]]
            [cheshire.core :as json]
            [ultima-verba.server :as server]
            [ultima-verba.state :as state]
            [ultima-verba.ai :as ai]
            [ultima-verba.case-file :as case-file]))

(defn room-request [name case-id]
  {:request-method :post
   :uri "/rooms"
   :headers {"content-type" "application/json"}
   :body (java.io.StringReader.
           (json/generate-string
             {:name name
              :case case-id}))})

(defn response-body [response]
  (json/parse-string (:body response) true))

(fact "Server creates a normal room"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            body (response-body response)
            room (state/get-room (:code body))]

        (:status response) => 200
        (:host room) => "Mina"
        (:status room) => :waiting
        (:fallback body) => false
        (string? (:token body)) => true))

(fact "Server creates an AI room"
      (state/reset-state!)
      (let [generated-case (assoc (case-file/find-case 4)
                             :title "The Secret Museum"
                             :id "ai-test")]

        (with-redefs [ai/generate-case (fn [] generated-case)]
          (let [response (server/app (room-request "Mina" "ai"))
                body (response-body response)
                room (state/get-room (:code body))]

            (:status response) => 200
            (:host room) => "Mina"
            (:status room) => :waiting
            (:fallback body) => false
            (get-in room [:case :title]) => "The Secret Museum"
            (get-in room [:case :id]) => "ai-test"))))

(fact "Server uses a normal case when AI fails"
      (state/reset-state!)
      (with-redefs [ai/generate-case
                    (fn [] (throw (Exception. "AI failed")))]
        (let [response (server/app (room-request "Mina" "ai"))
              body (response-body response)
              room (state/get-room (:code body))]

          (:status response) => 200
          (:fallback body) => true
          (get-in room [:case :id]) => 1)))

(fact "Server rejects an empty player name"
      (state/reset-state!)
      (let [response (server/app (room-request "" "ai"))]
        (:status response) => 400))

(fact "A player cannot create two rooms"
      (state/reset-state!)
      (server/app (room-request "Mina" 4))

      (let [response (server/app (room-request "Mina" "ai"))]
        (:status response) => 400))

(fact "Server gives a valid token to the host"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            body (response-body response)
            token (:token body)
            request {:headers {"x-token" token}}]

        (server/token-name request) => "Mina"))

(defn leave-request [token]
  {:request-method :post
   :uri "/leave"
   :headers {"x-token" token}})

(fact "Player can leave a waiting room"
      (state/reset-state!)
      (let [code (state/create-room! "Mina" 4)]
        (state/join-room! code "Ana")

        (let [token (server/new-token! "Ana")
              response (server/app (leave-request token))]

          (:status response) => 200
          (:left (response-body response)) => true
          (state/room-of "Ana") => nil
          (count (:players (state/get-room code))) => 1)))

(fact "When host leave, another player become hoste"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            body (response-body response)
            code (:code body)
            token (:token body)]

        (state/join-room! code "Ana")
        (state/join-room! code "Marko")

        (server/app (leave-request token))

        (:host (state/get-room code)) => "Ana"
        (count (:players (state/get-room code))) => 2))

(fact "Delitin the empty room"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            body (response-body response)
            code (:code body)
            token (:token body)]

        (server/app (leave-request token))

        (state/get-room code) => nil))

(fact "Player cannot leave with an invalid token"
      (state/reset-state!)
      (let [response (server/app (leave-request "wrong-token"))]
        (:status response) => 400))

(fact "Token is removed after leaving the room"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            token (:token (response-body response))
            request (leave-request token)]

        (server/app request)

        (server/token-name request) => nil))

(fact "Server recognizes the room host"
      (state/reset-state!)
      (let [response (server/app (room-request "Mina" 4))
            body (response-body response)
            code (:code body)
            token (:token body)
            request {:request-method :get
                     :uri (str "/rooms/" code)
                     :headers {"x-token" token}}
            info (response-body (server/app request))]

        (:host info) => "Mina"
        (:is-host info) => true))