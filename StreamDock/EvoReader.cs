using System;
using System.IO;
using System.IO.MemoryMappedFiles;
using System.Threading;

// Child of the Stream Dock plugin. Never create, modify or retain game pages after exit.
class EvoReader {
    static volatile bool done;
    static MemoryMappedViewAccessor Open(string key,int size) {
        using (var file=MemoryMappedFile.OpenExisting(@"Local\acevo_pmf_"+key,MemoryMappedFileRights.Read))
            return file.CreateViewAccessor(0,size,MemoryMappedFileAccess.Read);
    }
    static bool Read(MemoryMappedViewAccessor view,byte[] data,int offset,int count) {
        for(int i=0;i<3;i++) {
            view.ReadArray<byte>(0,data,offset,count);
            if(BitConverter.ToInt32(data,offset)==view.ReadInt32(0))return true;
        }
        return false;
    }
    static void Run(Stream output) {
        using(var phys=Open("physics",800))
        using(var gfx=Open("graphics",3124))
        using(var meta=Open("static",208)) {
            var bytes=new byte[4132];
            int? previous=null;int stale=0;
            while(!done) {
                Thread.Sleep(16);
                if(!Read(phys,bytes,0,800)||!Read(gfx,bytes,800,3124))continue;
                int id=BitConverter.ToInt32(bytes,0);
                if(previous==id) {
                    if(++stale>100)return;
                    continue;
                }
                previous=id;stale=0;
                // Discard driver identifiers and names before writing to the local pipe.
                Array.Clear(bytes,808,32);Array.Clear(bytes,3820,66);
                meta.ReadArray<byte>(0,bytes,3924,208);
                output.Write(bytes,0,bytes.Length);
            }
        }
    }
    static void Main(){
        var monitor=new Thread(delegate(){try{Console.ReadLine();}finally{done=true;}});
        monitor.IsBackground=true;monitor.Start();
        using(var output=Console.OpenStandardOutput()){
            while(!done) {
                try { Run(output); }
                catch(FileNotFoundException) {}
                catch(UnauthorizedAccessException){ Console.Error.WriteLine("access"); }
                catch(ArgumentException){ Console.Error.WriteLine("layout"); }
                catch(IOException){ if(done)return; }
                Thread.Sleep(850);
            }
        }
    }
}
