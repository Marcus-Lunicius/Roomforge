package dormouse

/*
#cgo LDFLAGS: -ldormouse_chip -lstdc++ -lm
#include <stdbool.h>
#include <stdint.h>

typedef struct {
    float x, y, z;
    float nx, ny, nz;
} DormouseVertex;

typedef struct {
    DormouseVertex* vertices;
    uint32_t* indices;
    float compressionRatio;
} DormouseMesh;

bool dormouse_probe_hardware(uint32_t magic_key);
DormouseMesh* dormouse_synthesize_room(const float* depth_points, int point_count, float bevel_radius, int lod_level);
void dormouse_free_mesh(DormouseMesh* mesh);
*/
import "C"
import (
	"errors"
	"sync"
	"unsafe"
)

type ChipTelemetry struct {
	Active           bool
	CompressionRatio float32
	VerticesEmitted  int
}

type DormouseController struct {
	mu       sync.RWMutex
	unlocked bool
}

func NewDormouseController() *DormouseController {
	return &DormouseController{unlocked: false}
}

// UnlockHiddenChip validates the secret hex key to wake the Dormouse engine
func (d *DormouseController) UnlockHiddenChip(secretKey int64) bool {
	d.mu.Lock()
	defer d.mu.Unlock()

	ok := bool(C.dormouse_probe_hardware(C.uint32_t(secretKey)))
	d.unlocked = ok
	return ok
}

// ProcessScanBuffer runs C++ synthesis off the main UI thread
func (d *DormouseController) ProcessScanBuffer(points []float32, bevel float32, lod int) (ChipTelemetry, error) {
	d.mu.RLock()
	isUnlocked := d.unlocked
	d.mu.RUnlock()

	if !isUnlocked {
		return ChipTelemetry{Active: false}, errors.New("dormouse chip is sleeping: invalid unlock key")
	}
	if len(points) < 3 {
		return ChipTelemetry{Active: true}, errors.New("insufficient spatial points")
	}

	pointCount := len(points) / 3
	cPtr := (*C.float)(unsafe.Pointer(&points[0]))

	mesh := C.dormouse_synthesize_room(cPtr, C.int(pointCount), C.float(bevel), C.int(lod))
	if mesh == nil {
		return ChipTelemetry{Active: true}, errors.New("dormouse synthesis failed")
	}
	defer C.dormouse_free_mesh(mesh)

	return ChipTelemetry{
		Active:           true,
		CompressionRatio: float32(mesh.compressionRatio),
		VerticesEmitted:  pointCount / max(1, lod),
	}, nil
}

func max(a, b int) int {
	if a > b {
		return a
	}
	return b
}
