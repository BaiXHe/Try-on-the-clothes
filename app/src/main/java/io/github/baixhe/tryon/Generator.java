package io.github.baixhe.tryon;

import ai.onnxruntime.*;
import java.nio.ByteBuffer;
import java.util.HashMap;

public final class Generator {
    private Generator() {}
    public static byte[] fill(String path, int width, int height, byte[] rgb, byte[] mask) throws OrtException {
        int area = width * height;
        if (width < 64 || height < 64 || rgb.length != area*3 || mask.length != area)
            throw new IllegalArgumentException("Bad inpainting dimensions");
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(2);
            opts.setInterOpNumThreads(1);
            try (OrtSession session = env.createSession(path, opts);
                 OnnxTensor src = OnnxTensor.createTensor(env, ByteBuffer.wrap(rgb),
                         new long[]{1,3,height,width}, OnnxJavaType.UINT8);
                 OnnxTensor hole = OnnxTensor.createTensor(env, ByteBuffer.wrap(mask),
                         new long[]{1,1,height,width}, OnnxJavaType.UINT8)) {
                HashMap<String,OnnxTensor> inputs = new HashMap<>();
                inputs.put("image",src);
                inputs.put("mask",hole);
                try (OrtSession.Result result = session.run(inputs)) {
                    ByteBuffer output = ((OnnxTensor)result.get(0)).getByteBuffer();
                    if(output.remaining()!=rgb.length) throw new IllegalStateException("Invalid model output");
                    byte[] copy = new byte[rgb.length];
                    output.get(copy);
                    return copy;
                }
            }
        }
    }
}
