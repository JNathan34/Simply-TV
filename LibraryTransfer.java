package uk.plexpoint.tvhome;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** One bounded pass. No device or UI calls, and no mutation of the input lists. */
final class LibraryTransfer {
    static final class Result {
        final String revision;
        final long latest;
        final LinkedHashMap<String,Title> watch,likes;
        final String watchJson,likesJson;
        Result(String rev,LibraryChoices book,List<Title> saved,List<Title> liked,String server)throws Exception{
            revision=rev;
            if(book==null){
                latest=0;watch=likes=null;watchJson=likesJson=null;return;
            }
            long stamp=0;
            for(LibraryChoices.Event choice:book.latest.values())stamp=Math.max(stamp,choice.at);
            latest=stamp;
            watch=book.apply(true,server,saved);likes=book.apply(false,server,liked);
            watchJson=Title.pack(watch.values()).toString();likesJson=Title.pack(likes.values()).toString();
        }
    }
    private static String version(SortedMap<String,DriveLayout.File> files){
        StringBuilder tag=new StringBuilder();
        for(DriveLayout.File file:files.values())tag.append(file.writer).append(':').append(file.revision).append('\n');
        return LibraryChoices.digest(tag.toString());
    }
    private static void importOld(List<Title> source,boolean watch,String writer,LibraryChoices own,LibraryChoices all)throws Exception{
        // Legacy local saves have no reliable edit timestamp. Only carry them
        // forward when no other TV has ever added OR removed that choice.
        long sequence=0;
        for(Title title:source){
            if(!LibraryChoices.supported(title)||all.latest.containsKey(LibraryChoices.key(watch,title)))continue;
            LibraryChoices.Event event=LibraryChoices.Event.make(writer,title,watch,true,++sequence);
            own.put(event);all.put(event);
        }
    }
    static Result sync(DriveLayout drive,String owner,String writer,String known,boolean first,
                       List<Title> saved,List<Title> liked,String server,Collection<String> edits,long now)throws Exception{
        if(!LibraryChoices.writer(writer)||!owner.matches("[a-f0-9]{64}"))throw new IOException();
        String account=LibraryChoices.account(owner);
        SortedMap<String,DriveLayout.File> files=drive.libraries();
        String before=version(files);
        if(!first&&edits.isEmpty()&&before.equals(known))return new Result(before,null,saved,liked,server);
        LibraryChoices own=new LibraryChoices(),all=new LibraryChoices();
        for(DriveLayout.File file:files.values()){
            LibraryChoices part=LibraryChoices.read(account,file.writer,drive.download(file),now);
            all.include(part);
            if(writer.equals(file.writer))own=part;
        }
        int old=own.latest.size();
        boolean dirty=false;
        for(String value:edits){
            LibraryChoices.Event event=LibraryChoices.Event.read(writer,new JSONArray(value),now);
            if(event.wins(own.latest.get(event.id))){own.put(event);all.put(event);dirty=true;}
        }
        if(first){
            importOld(saved,true,writer,own,all);
            importOld(liked,false,writer,own,all);
        }
        if(!files.isEmpty()||dirty||old!=own.latest.size()){
            // Confirm privacy and the input revisions again before using a
            // downloaded snapshot or writing this installation's own file.
            if(!version(drive.libraries()).equals(before))throw new DriveLayout.Problem("Library changed. Checking again shortly.");
        }
        if(dirty||old!=own.latest.size()){
            byte[] payload=own.bytes(account,writer);
            DriveLayout.File stored=drive.saveLibrary(files.get(writer),payload,writer);
            // A lost create response, a duplicate file or an interrupted
            // upload must never be treated as a successful sync.
            JSONObject check=drive.download(stored);
            byte[] confirmed=LibraryChoices.read(account,writer,check,now).bytes(account,writer);
            if(!Arrays.equals(payload,confirmed))throw new IOException("Library read-back failed");
            files.put(writer,stored);
            if(!version(drive.libraries()).equals(version(files)))throw new DriveLayout.Problem("Library changed. Checking again shortly.");
        }
        return new Result(version(files),all,saved,liked,server);
    }
    private LibraryTransfer(){}
}
