package io.github.baixhe.tryon;

public class Check {
    public static void main(String[] args) throws Exception {
        int size=512, n=size*size;
        byte[] mask=new byte[n], rgb=new byte[n*3];
        for (int i=0;i<n;i++) {
            int x=i%size,y=i/size;
            mask[i]=(byte)((x>205 && x<310 && y>200 && y<320)?0:255);
            for(int c=0;c<3;c++) rgb[c*n+i]=(byte)(mask[i]==0?0:70+40*c+x/8);
        }
        byte[] out=Generator.fill("src/main/assets/migan.onnx",size,size,rgb,mask);
        int changed=0;
        for(int i=0;i<n;i++) if(mask[i]==0 && out[i]!=0) changed++;
        if(changed<5000) throw new AssertionError("Failed to synthesize missing pixels");
        System.out.println("Model inference OK. Filled pixels: "+changed);
    }
}
