(ns ultima-verba.server
  (:require [ring.adapter.jetty :as jetty]
            [reitit.ring :as ring]
            [cheshire.core :as json]
            [ultima-verba.case-file :as case-file]
            [ultima-verba.room :as room]
            [ultima-verba.state :as state]))

(defn handler [request]
  {:status 200
   :headers {"Content-Type" "text/plain"}
   :body "Game server is running!!!"})

(defn json-response [data]
  {:status 200
   :headers {"Content-Type" "application/json"}
   :body (json/generate-string data)})

(defn error-response [status message]
  {:status status
   :headers {"Content-Type" "application/json"}
   :body (json/generate-string {:error message})})

(defn read-body [request]
  (json/parse-string (slurp (:body request)) true))

(defn cases-handler [request]
  (json-response (case-file/get-case-titles)))

(defn rooms-handler [request]
  (json-response (state/waiting-rooms)))

(defn create-room-handler [request]
  (let [body (read-body request)
        code (state/create-room! (:name body) (:case body))]
    (if code
      (json-response {:code code})
      (error-response 400 "Room can not be created"))))

(defn room-handler [request]
  (let [code (get-in request [:path-params :code])
        current-room (state/get-room code)]
    (if current-room
      (json-response (room/get-room-info current-room))
      (error-response 404 "Room not found"))))

(defn join-room-handler [request]
  (let [code (get-in request [:path-params :code])
        body (read-body request)]
    (if (state/join-room! code (:name body))
      (json-response {:code code :name (:name body)})
      (error-response 400 "Could not join the room"))))

(def app
  (ring/ring-handler
    (ring/router
      [["/" {:get handler}]
       ["/cases" {:get cases-handler}]
       ["/rooms" {:get rooms-handler
                  :post create-room-handler}]
       ["/rooms/:code" {:get room-handler}]
       ["/rooms/:code/join" {:post join-room-handler}]])
    (ring/create-default-handler)))

(defn start-server [port]
  (jetty/run-jetty app {:port port :join? false}))

(defn -main []
  (start-server 3000)
  (println "Server started -> http://localhost:3000"))