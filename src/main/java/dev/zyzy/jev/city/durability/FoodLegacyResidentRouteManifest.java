package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.util.math.ChunkPos;

/** Directory/header discovery only. Entity payloads are read solely by the existing native worker. */
public record FoodLegacyResidentRouteManifest(String digest,List<ChunkPos> chunks) {
    public static final int MAX_REGIONS=128;
    private static final Pattern REGION=Pattern.compile("r\\.(-?[0-9]+)\\.(-?[0-9]+)\\.mca");
    public FoodLegacyResidentRouteManifest {chunks=List.copyOf(chunks);}
    public static FoodLegacyResidentRouteManifest discover(Path directory) throws IOException {
        var root=directory.toAbsolutePath().normalize();
        if(Files.isSymbolicLink(root)||!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw invalid("directory");
        var chunks=new ArrayList<ChunkPos>();var description=new StringBuilder("legacy-native-directory-v1\n");int regions=0;
        List<Path> entries;
        try(var stream=Files.list(root)){entries=stream.limit(MAX_REGIONS+FoodLegacyNativeReadAccess.MAX_CHUNKS+1L).sorted().toList();}
        if(entries.size()>MAX_REGIONS+FoodLegacyNativeReadAccess.MAX_CHUNKS)throw invalid("directory-capacity");
        for(var file:entries){
            var name=file.getFileName().toString();var match=REGION.matcher(name);
            if(!match.matches()&&!name.endsWith(".mcc"))continue;
            var attributes=Files.readAttributes(file,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!attributes.isRegularFile()||attributes.isSymbolicLink())throw invalid("file");
            description.append(name).append(':').append(attributes.size()).append(':').append(attributes.lastModifiedTime()).append('\n');
            if(!match.matches())continue;
            if(++regions>MAX_REGIONS)throw invalid("region-capacity");
            int regionX,regionZ;
            try{regionX=Integer.parseInt(match.group(1));regionZ=Integer.parseInt(match.group(2));}catch(NumberFormatException bad){throw invalid("coordinate");}
            // Empty region files can exist without any native entity allocation.
            if(attributes.size()==0)continue;
            if(attributes.size()<8192||attributes.size()>1024L*1024*1024)throw invalid("header-size");
            var buffer=ByteBuffer.allocate(8192).order(ByteOrder.BIG_ENDIAN);
            try(var channel=FileChannel.open(file,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
                while(buffer.hasRemaining())if(channel.read(buffer)<0)throw invalid("partial-header");
            }
            description.append(FoodEndpointSaveWitness.snapshotDigest(buffer.array())).append('\n');buffer.flip();
            var used=new HashSet<Integer>();used.add(0);used.add(1);
            for(int slot=0;slot<1024;slot++){
                int allocation=buffer.getInt(),offset=allocation>>>8,sectors=allocation&255;
                if(allocation==0)continue;
                // Native writeChunk writes only the compressed stream, whereas close alone
                // pads the final sector. A complete stream may therefore end before its
                // allocated final sector boundary; require its header inside actual EOF
                // and permit only that final partial sector, never an allocation beyond it.
                long roundedEof=((attributes.size()+4095)/4096)*4096;
                if(offset<2||sectors<1||(long)offset*4096+5>attributes.size()
                        ||((long)offset+sectors)*4096>roundedEof)throw invalid("allocation");
                for(int sector=offset;sector<offset+sectors;sector++)if(!used.add(sector))throw invalid("overlap");
                int x,z;try{x=Math.addExact(Math.multiplyExact(regionX,32),slot&31);z=Math.addExact(Math.multiplyExact(regionZ,32),slot>>>5);}catch(ArithmeticException bad){throw invalid("coordinate");}
                chunks.add(new ChunkPos(x,z));if(chunks.size()>FoodLegacyNativeReadAccess.MAX_CHUNKS)throw invalid("chunk-capacity");
            }
        }
        return new FoodLegacyResidentRouteManifest(FoodEndpointSaveWitness.snapshotDigest(description.toString().getBytes(StandardCharsets.UTF_8)),chunks);
    }
    private static IOException invalid(String reason){return new IOException("legacy-native-manifest-"+reason);}
}
