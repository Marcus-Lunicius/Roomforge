package main

import (
	"encoding/json"
	"log"
	"net"
	"net/http"
	"sync"
	"time"
)
type ScanRequest struct {
	RoomID     string   `json:"roomId"`
	Targets    []string `json:"targets"`
	TimeoutMS  int      `json:"timeoutMs"`
	MaxWorkers int      `json:"maxWorkers"`
}
type ScanResult struct {
	RoomID   string   `json:"roomId"`
	Devices  []Device `json:"devices"`
	Duration string   `json:"duration"`
}
type Device struct {
	Address string `json:"address"`
	Port    string `json:"port"`
	Open    bool   `json:"open"`
	Latency string `json:"latency"`
}
func scanTarget(target string, timeout time.Duration) Device {
	host, port, err := net.SplitHostPort(target)
	if err != nil {
		return Device{Address: target, Open: false, Latency: "invalid target"}
	}
	started := time.Now()
	connection, err := net.DialTimeout("tcp", net.JoinHostPort(host, port), timeout)
	latency := time.Since(started).Round(time.Millisecond).String()
	if err != nil {
		return Device{Address: host, Port: port, Open: false, Latency: latency}
	}
	connection.Close()
	return Device{Address: host, Port: port, Open: true, Latency: latency}
}
func scanRoom(request ScanRequest) ScanResult {
	started := time.Now()
	timeout := time.Duration(request.TimeoutMS) * time.Millisecond
	if timeout <= 0 {
		timeout = 750 * time.Millisecond
	}
	workers := request.MaxWorkers
	if workers < 1 {
		workers = 8
	}
	jobs := make(chan string)
	results := make(chan Device)
	var waitGroup sync.WaitGroup
	for worker := 0; worker < workers; worker++ {
		waitGroup.Add(1)
		go func() {
			defer waitGroup.Done()
			for target := range jobs {
				results <- scanTarget(target, timeout)
			}
		}()
	}
	go func() {
		for _, target := range request.Targets {
			jobs <- target
		}
		close(jobs)
		waitGroup.Wait()
		close(results)
	}()
	devices := make([]Device, 0, len(request.Targets))
	for result := range results {
		devices = append(devices, result)
	}
	return ScanResult{
		RoomID:   request.RoomID,
		Devices:  devices,
		Duration: time.Since(started).Round(time.Millisecond).String(),
	}
}

func handleScan(writer http.ResponseWriter, request *http.Request) {
	if request.Method != http.MethodPost {
		http.Error(writer, "method must be POST", http.StatusMethodNotAllowed)
		return
	}
	var scanRequest ScanRequest
	if err := json.NewDecoder(request.Body).Decode(&scanRequest); err != nil {
		http.Error(writer, err.Error(), http.StatusBadRequest)
		return
	}
	if scanRequest.RoomID == "" || len(scanRequest.Targets) == 0 {
		http.Error(writer, "roomId and targets are required", http.StatusBadRequest)
		return
	}
	writer.Header().Set("Content-Type", "application/json")
	json.NewEncoder(writer).Encode(scanRoom(scanRequest))
}

func main() {
	http.HandleFunc("/v1/rooms/scan", handleScan)
	log.Println("RoomForge scanner listening on :8080")
	log.Fatal(http.ListenAndServe(":8080", nil))
}
