package uk.plexpoint.tvhome;

import java.io.*;
import java.util.*;
import org.json.*;
import static uk.plexpoint.tvhome.LibraryDriveFixture.require;

/** Run the production REST client and merge policy without opening a network socket. */
public final class LibrarySyncCheck {
    static String fill(String c,int n){return String.join("",Collections.nCopies(n,c));}
    static final String FIRST=fill("a",64),SECOND=fill("b",64),P=fill("c",32),Q=fill("d",32),R=fill("e",32),SERVER="same-library";
    static final long NOW=1800000000000L;
    static class TV {
        LibraryDriveFixture drive;
        String owner=FIRST,writer,known="",server=SERVER;
        ArrayList<Title> saved=new ArrayList<>(),likes=new ArrayList<>();
        final List<String> edits=new ArrayList<>();
        TV(LibraryDriveFixture drive,String writer){this.drive=drive;this.writer=writer;}
        void press(Title title,boolean watch,boolean add,long delta)throws Exception{
            LibraryChoices.Event e=LibraryChoices.Event.make(writer,title,watch,add,NOW+delta);
            require(e!=null,"title cannot sync");
            edits.add(e.json().toString());
            List<Title> list=watch?saved:likes;
            list.removeIf(t->t.key().equals(title.key()));if(add)list.add(title);
        }
        void sync()throws Exception{
            LibraryTransfer.Result r=LibraryTransfer.sync(drive.client(),owner,writer,known,known.isEmpty(),saved,likes,server,edits,NOW);
            known=r.revision;edits.clear();
            if(r.watch!=null){
                saved=Title.unpack(new JSONArray(r.watchJson));likes=Title.unpack(new JSONArray(r.likesJson));
            }
        }
        void reject(String label)throws Exception{
            String old=known;List<Title> before=new ArrayList<>(saved);int waiting=edits.size();
            try{sync();throw new AssertionError(label);}catch(IOException|JSONException expected){}
            require(before.equals(saved)&&waiting==edits.size()&&old.equals(known),label+" mutated local state");
        }
    }
    static Title movie(String id){
        Title t=new Title(Title.PLEX,id,"Test film "+id);
        t.kind="movie";t.server=SERVER;t.section="local-only";t.progress=.62f;
        t.art="/library/metadata/"+id+"/art/1700000000";
        t.summary="not synced";t.thumb="https://private.test/photo?token=not-for-sync";
        t.logo="/library/metadata/"+id+"/clearLogo?X-Plex-Token=not-for-sync";
        t.genre="Action";t.rating="PG";t.runtime=91;t.year="2025";return t;
    }
    public static void main(String[]args)throws Exception{
        LibraryDriveFixture shared=new LibraryDriveFixture();
        TV a=new TV(shared,P),b=new TV(shared,Q);
        Title one=movie("1"),two=movie("2");
        a.sync();b.sync();
        require(shared.creates==0&&a.saved.isEmpty(),"no empty files");
        a.press(one,true,true,1);a.press(one,false,true,2);a.sync();
        require(shared.creates==1&&shared.reads==1&&a.saved.get(0).progress>.6f,"read back and retain local progress");
        String json=shared.docs.get("file_1").content;
        for(String secret:new String[]{FIRST,SERVER,"not-for-sync","private.test","local-only","not synced","Token","\"pr\"","\"summary\""})
            require(!json.contains(secret),"sensitive metadata");
        b.sync();
        require(b.saved.size()==1&&b.likes.size()==1&&b.saved.get(0).key().equals(one.key()),"new device missing watchlist or likes");
        require(b.saved.get(0).art.equals(one.art)&&b.saved.get(0).progress==0&&b.saved.get(0).thumb.isEmpty(),"unexpected imported metadata");
        int reads=shared.reads;
        b.sync();require(shared.reads==reads&&shared.creates==1,"unchanged sync wasted a download or created a file");
        a.press(one,true,false,4);
        b.press(two,true,true,3);b.press(two,false,true,4);
        b.sync();a.sync();b.sync();
        for(TV tv:Arrays.asList(a,b))require(tv.saved.size()==1&&tv.saved.get(0).id.equals("2")&&tv.likes.size()==2,"split-device merge");
        require(shared.creates==2&&shared.patches==1,"two writers use two files");
        a.press(two,false,false,12);b.press(two,false,false,6);b.press(two,false,true,7);
        a.sync();b.sync();a.sync();
        require(a.likes.size()==1&&b.likes.size()==1&&b.saved.size()==1,"delayed old add resurrected removal");
        b.press(two,true,false,18);a.press(two,true,true,18);a.sync();b.sync();a.sync();
        require(a.saved.isEmpty()&&b.saved.isEmpty(),"equal timestamp removal should win");
        a.press(two,true,true,19);a.sync();b.sync();require(b.saved.size()==1,"re-add lost");
        TV old=new TV(shared,R);old.saved.add(one);old.saved.add(movie("3"));old.likes.add(two);
        old.sync();a.sync();
        require(old.saved.size()==2&&a.saved.size()==2&&a.likes.size()==1&&old.likes.size()==1,"existing lists migrated over removal");
        require(old.saved.stream().noneMatch(t->t.id.equals("1")),"stale migration resurrected title");
        TV otherServer=new TV(shared,R);otherServer.server="different-server";otherServer.sync();
        require(otherServer.saved.isEmpty()&&otherServer.likes.isEmpty(),"Plex rating key used on unrelated server");
        TV otherPerson=new TV(new LibraryDriveFixture(),P);otherPerson.owner=SECOND;otherPerson.sync();
        require(otherPerson.saved.isEmpty()&&otherPerson.likes.isEmpty(),"profile leak");
        otherPerson.drive=shared;otherPerson.known="";otherPerson.reject("rejected other account's file");
        System.out.println("Library sync passed. Separate owners, two-way edits, migration, progress, removal ties and Plex server identity.");

        LibraryDriveFixture offline=new LibraryDriveFixture();
        TV retry=new TV(offline,P);
        retry.press(one,true,true,1);offline.drop=true;retry.reject("lost response");
        offline.drop=false;retry.sync();
        require(offline.creates==1&&offline.patches==0&&retry.saved.size()==1,"non-idempotent retry");
        retry.press(one,true,false,2);offline.duplicate=true;retry.reject("duplicate writer");
        offline.duplicate=false;offline.incomplete=true;retry.reject("incomplete Drive list");offline.incomplete=false;
        LibraryDriveFixture.Doc entry=offline.docs.get("file_1");
        entry.shared=true;retry.reject("shared file");entry.shared=false;
        offline.torn=true;retry.reject("incomplete download");offline.torn=false;
        offline.mutate=true;retry.reject("revision changed before upload");offline.mutate=false;
        require(offline.patches==0,"unsafe write");
        retry.sync();
        require(offline.patches==1&&retry.saved.isEmpty(),"retry update");
        require(!entry.content.contains("Test film")&&!entry.content.contains("art"),"removal leaked title data");
        TV bad=new TV(new LibraryDriveFixture(),P);bad.press(one,true,true,1);
        bad.drive.torn=true;bad.reject("upload integrity");bad.drive.torn=false;bad.sync();
        require(bad.drive.creates==1&&bad.saved.size()==1,"failed read-back recovery");
        System.out.println("Drive resilience passed. Failed read-back, interrupted uploads, shared or corrupt files, incomplete search and revision conflicts.");

        LibraryDriveFixture media=new LibraryDriveFixture();
        TV send=new TV(media,P),receive=new TV(media,Q);
        Title yt=new Title(Title.VIDEO,"abcdefghij_","A video 🎞");yt.feed="A channel";
        yt.channelId="UC"+fill("x",22);yt.art="https://example.test/never";
        Title channel=new Title(Title.CHANNEL,yt.channelId,"Some creator");
        Title guide=new Title(Title.GUIDE,"21000","A series");guide.provider="BBC";guide.streamId="123456";
        guide.art="https://static.tvmaze.com/uploads/images/original_untouched/320/801189.jpg";
        Title device=new Title(Title.PREVIEW,"intent:private","local preview");
        send.saved.add(device);
        for(Title t:Arrays.asList(yt,channel,guide))send.press(t,true,true,3);
        send.sync();receive.sync();
        require(send.saved.size()==4&&receive.saved.size()==3,"portable saves");
        require(receive.saved.stream().anyMatch(t->t.channelId.equals(yt.channelId)&&t.art.endsWith("/maxresdefault.jpg")),"YouTube thumbnail");
        require(receive.saved.stream().anyMatch(t->t.streamId.equals("123456")&&t.art.equals(guide.art)),"guide metadata");
        require(!media.docs.get("file_1").content.contains("never"),"unsafe art");
        require(!LibraryChoices.supported(device)&&!LibraryChoices.supported(movie("private")),"local URI accepted");
        require(LibraryChoices.Event.make(P,new Title(Title.VIDEO,yt.id,"https://private.test"),true,true,NOW)==null,"sensitive label");
        require(!LayoutData.watches("local.alice.lists.writer","local.alice."),"writer identity in layout");
        System.out.println("Metadata passed. YouTube, guide, local previews, safe art, and per-device sync identity.");
    }
}
