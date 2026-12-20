import struct
import math

def generate_room_mesh(width: float, depth: float, height: float, bevel: float = 0.05) -> dict:
    """
    Generates a procedural 3D room shell with beveled edges and returns
    flat vertex/index arrays ready for Kotlin/OpenGL/SceneView consumption.
    """
    hw, hd = width / 2.0, depth / 2.0
    b = min(bevel, hw * 0.2, hd * 0.2, height * 0.2)

    # Core floor + wall inner/outer profile vertices (x, y, z)
    vertices = [
        # Floor inner quad
        -hw + b, 0.0, -hd + b,
         hw - b, 0.0, -hd + b,
         hw - b, 0.0,  hd - b,
        -hw + b, 0.0,  hd - b,
        # Floor bevel outer ring
        -hw, b, -hd,
         hw, b, -hd,
         hw, b,  hd,
        -hw, b,  hd,
        # Top wall ring
        -hw, height, -hd,
         hw, height, -hd,
         hw, height,  hd,
        -hw, height,  hd,
    ]

    indices = [
        # Floor
        0, 1, 2,  0, 2, 3,
        # Bevel transition
        0, 4, 5,  0, 5, 1,
        1, 5, 6,  1, 6, 2,
        2, 6, 7,  2, 7, 3,
        3, 7, 4,  3, 4, 0,
        # Walls
        4, 8, 9,  4, 9, 5,
        5, 9, 10, 5, 10, 6,
        6, 10, 11, 6, 11, 7,
        7, 11, 8, 7, 8, 4,
    ]

    return {
        "vertices": vertices,
        "indices": indices,
        "vertex_count": len(vertices) // 3,
        "triangle_count": len(indices) // 3
    }

def export_room_dat(filepath: str, width: float, depth: float, height: float, bevel: float) -> str:
    mesh = generate_room_mesh(width, depth, height, bevel)
    verts = mesh["vertices"]
    idxs = mesh["indices"]

    with open(filepath, "wb") as f:
        # Header: Magic "RF3D" + vertex count + index count
        f.write(b"RF3D")
        f.write(struct.pack("<II", len(verts), len(idxs)))
        f.write(struct.pack(f"<{len(verts)}f", *verts))
        f.write(struct.pack(f"<{len(idxs)}I", *idxs))

    return filepath
  
