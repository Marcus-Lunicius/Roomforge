package roomforge

import (
	"encoding/json"
	"errors"
	"math"
	"net/http"
	"sync"
	"time"
)

type RoomCalculationRequest struct {
	RoomID                string  `json:"roomId"`
	WidthMeters           float64 `json:"widthMeters"`
	DepthMeters           float64 `json:"depthMeters"`
	HeightMeters          float64 `json:"heightMeters"`
	WallThicknessMeters   float64 `json:"wallThicknessMeters"`
	PrintScaleDenominator int     `json:"printScaleDenominator"`
	BedSizeMm             float64 `json:"bedSizeMm"`
}

type RoomCalculationResponse struct {
	RoomID                 string  `json:"roomId"`
	FloorAreaSqMeters      float64 `json:"floorAreaSqMeters"`
	PerimeterMeters        float64 `json:"perimeterMeters"`
	VolumeCubicMeters      float64 `json:"volumeCubicMeters"`
	NetFloorAreaSqMeters   float64 `json:"netFloorAreaSqMeters"`
	PrintedWidthMm         float64 `json:"printedWidthMm"`
	PrintedDepthMm         float64 `json:"printedDepthMm"`
	FitsPrintBed           bool    `json:"fitsPrintBed"`
	SuggestedScaleDenom    *int    `json:"suggestedScaleDenominator,omitempty"`
	EstimatedFilamentGrams float64 `json:"estimatedFilamentGrams"`
	ComputedAtEpochMs      int64   `json:"computedAtEpochMs"`
}

var (
	ErrInvalidDimensions = errors.New("width, depth, and height must be positive finite numbers")
	ErrInvalidWall       = errors.New("wall thickness must be non-negative")
	ErrInvalidScale      = errors.New("print scale denominator must be between 10 and 500")
	ErrInvalidBedSize    = errors.New("bed size must be positive")
	ErrEmptyRoomID       = errors.New("roomId must not be empty")
)

type ChipCache struct {
	mu      sync.RWMutex
	entries map[string]RoomCalculationResponse
	ttl     time.Duration
}

func NewChipCache(ttl time.Duration) *ChipCache {
	if ttl <= 0 {
		ttl = 5 * time.Minute
	}
	return &ChipCache{
		entries: make(map[string]RoomCalculationResponse),
		ttl:     ttl,
	}
}

func (c *ChipCache) Get(roomID string, now time.Time) (RoomCalculationResponse, bool) {
	c.mu.RLock()
	defer c.mu.RUnlock()
	entry, ok := c.entries[roomID]
	if !ok {
		return RoomCalculationResponse{}, false
	}
	age := time.Duration(now.UTC().UnixMilli()-entry.ComputedAtEpochMs) * time.Millisecond
	if age > c.ttl {
		return RoomCalculationResponse{}, false
	}
	return entry, true
}

func (c *ChipCache) Set(resp RoomCalculationResponse) {
	if resp.RoomID == "" {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	c.entries[resp.RoomID] = resp
}

func (c *ChipCache) Delete(roomID string) {
	c.mu.Lock()
	defer c.mu.Unlock()
	delete(c.entries, roomID)
}

func ValidateRequest(req RoomCalculationRequest) error {
	if req.RoomID == "" {
		return ErrEmptyRoomID
	}
	if !isFinitePositive(req.WidthMeters) || !isFinitePositive(req.DepthMeters) || !isFinitePositive(req.HeightMeters) {
		return ErrInvalidDimensions
	}
	if math.IsNaN(req.WallThicknessMeters) || math.IsInf(req.WallThicknessMeters, 0) || req.WallThicknessMeters < 0 {
		return ErrInvalidWall
	}
	if req.PrintScaleDenominator < 10 || req.PrintScaleDenominator > 500 {
		return ErrInvalidScale
	}
	if !isFinitePositive(req.BedSizeMm) {
		return ErrInvalidBedSize
	}
	return nil
}

func CalculateRoomChip(req RoomCalculationRequest, now time.Time) (RoomCalculationResponse, error) {
	if err := ValidateRequest(req); err != nil {
		return RoomCalculationResponse{}, err
	}
	floorArea := req.WidthMeters * req.DepthMeters
	perimeter := 2 * (req.WidthMeters + req.DepthMeters)
	volume := floorArea * req.HeightMeters
	innerWidth := math.Max(0, req.WidthMeters-2*req.WallThicknessMeters)
	innerDepth := math.Max(0, req.DepthMeters-2*req.WallThicknessMeters)
	netFloorArea := innerWidth * innerDepth
	scale := float64(req.PrintScaleDenominator)
	printedWidthMm := (req.WidthMeters * 1000) / scale
	printedDepthMm := (req.DepthMeters * 1000) / scale
	maxPrintedMm := math.Max(printedWidthMm, printedDepthMm)
	fitsBed := maxPrintedMm <= req.BedSizeMm
	var suggestedScale *int
	if !fitsBed {
		required := int(math.Ceil(maxPrintedMm * scale / req.BedSizeMm))
		rounded := roundUpScaleDenominator(required)
		suggestedScale = &rounded
	}
	slabVolumeCm3 := (floorArea * 0.08 * 1e6) / math.Pow(scale, 3)
	wallVolumeCm3 := (perimeter * req.WallThicknessMeters * req.HeightMeters * 1e6) / math.Pow(scale, 3)
	filamentGrams := (slabVolumeCm3*0.25 + wallVolumeCm3*0.85) * 1.24
	return RoomCalculationResponse{
		RoomID:                 req.RoomID,
		FloorAreaSqMeters:      round2(floorArea),
		PerimeterMeters:        round2(perimeter),
		VolumeCubicMeters:      round2(volume),
		NetFloorAreaSqMeters:   round2(netFloorArea),
		PrintedWidthMm:         round1(printedWidthMm),
		PrintedDepthMm:         round1(printedDepthMm),
		FitsPrintBed:           fitsBed,
		SuggestedScaleDenom:    suggestedScale,
		EstimatedFilamentGrams: round1(filamentGrams),
		ComputedAtEpochMs:      now.UTC().UnixMilli(),
	}, nil
}

func RoomCalculationChipHandler(clock func() time.Time, cache *ChipCache) http.HandlerFunc {
	if clock == nil {
		clock = time.Now
	}
	return func(w http.ResponseWriter, r *http.Request) {
		switch r.Method {
		case http.MethodPost:
			handleCalculate(w, r, clock, cache)
		case http.MethodGet:
			handleGetCached(w, r, clock, cache)
		default:
			w.Header().Set("Allow", "GET, POST")
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		}
	}
}

func handleCalculate(w http.ResponseWriter, r *http.Request, clock func() time.Time, cache *ChipCache) {
	defer r.Body.Close()
	var req RoomCalculationRequest
	dec := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20))
	dec.DisallowUnknownFields()
	if err := dec.Decode(&req); err != nil {
		writeJSONError(w, http.StatusBadRequest, "invalid JSON payload")
		return
	}
	now := clock()
	resp, err := CalculateRoomChip(req, now)
	if err != nil {
		writeJSONError(w, http.StatusUnprocessableEntity, err.Error())
		return
	}
	if cache != nil {
		cache.Set(resp)
	}
	writeJSON(w, http.StatusOK, resp)
}

func handleGetCached(w http.ResponseWriter, r *http.Request, clock func() time.Time, cache *ChipCache) {
	if cache == nil {
		writeJSONError(w, http.StatusNotFound, "cache disabled")
		return
	}
	roomID := r.URL.Query().Get("roomId")
	if roomID == "" {
		writeJSONError(w, http.StatusBadRequest, "roomId query parameter is required")
		return
	}
	resp, ok := cache.Get(roomID, clock())
	if !ok {
		writeJSONError(w, http.StatusNotFound, "room calculation not found")
		return
	}
	writeJSON(w, http.StatusOK, resp)
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func writeJSONError(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]string{"error": msg})
}

func isFinitePositive(v float64) bool {
	return !math.IsNaN(v) && !math.IsInf(v, 0) && v > 0
}

func roundUpScaleDenominator(denom int) int {
	presets := []int{20, 25, 50, 75, 100, 150, 200, 250, 500}
	for _, p := range presets {
		if p >= denom {
			return p
		}
	}
	return 500
}

func round1(v float64) float64 {
	return math.Round(v*10) / 10
}

func round2(v float64) float64 {
	return math.Round(v*100) / 100
}
