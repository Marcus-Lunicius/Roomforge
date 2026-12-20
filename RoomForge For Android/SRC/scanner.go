package roomforge

import (
	"errors"
	"sync"
)

type CameraState int

const (
	StateIdle CameraState = iota
	StateScanning
	StateDenied
)

type RoomScanner struct {
	mu           sync.Mutex
	state        CameraState
	framesParsed int
}

func NewRoomScanner() *RoomScanner {
	return &RoomScanner{state: StateIdle}
}

func (s *RoomScanner) OnPermissionResult(granted bool) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if !granted {
		s.state = StateDenied
		return errors.New("roomforge: camera permission denied")
	}
	s.state = StateScanning
	return nil
}

func (s *RoomScanner) ProcessCameraFrame(yuvData []byte, width, height int) (int, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.state != StateScanning {
		return 0, errors.New("roomforge: camera not active")
	}
	if len(yuvData) == 0 || width <= 0 || height <= 0 {
		return 0, errors.New("roomforge: invalid frame buffer")
	}
	s.framesParsed++
	return s.framesParsed, nil
}

func (s *RoomScanner) IsScanning() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.state == StateScanning
}

func (s *RoomScanner) StopCamera() {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.state = StateIdle
}
