(ns ultima-verba.server
  (:require [ring.adapter.jetty :as jetty]
            [reitit.ring :as ring]
            [cheshire.core :as json]
            [ultima-verba.case-file :as case-file]))

(defn handler [request]
  {:status 200
   :headers {"Content-Type" "text/plain"}
   :body "Game server is running!!!"})

(defn json-response [data]
  {:status 200
   :headers {"Content-Type" "application/json"}
   :body (json/generate-string data)})

(defn cases-handler [request]
  (json-response (case-file/get-case-titles)))

(def app
  (ring/ring-handler
    (ring/router
      [["/" {:get handler}]
       ["/cases" {:get cases-handler}]])
    (ring/create-default-handler)))

(defn start-server [port]
  (jetty/run-jetty app {:port port :join? false}))

(defn -main []
  (start-server 3000)
  (println "Server started -> http://localhost:3000"))