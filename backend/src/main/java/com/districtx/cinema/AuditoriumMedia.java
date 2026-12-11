package com.districtx.cinema;

import com.districtx.auth.Tokens.Identity;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AuditoriumMedia {
    record Media(UUID id,String kind,String caption,String credit,LocalDate capturedOn,int width,int height) {}
    private final JdbcTemplate db;
    AuditoriumMedia(JdbcTemplate db){this.db=db;}
    private ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    private void owner(long screen,UUID user){
        if(db.queryForList("select ci.venue_id from screen s join cinema ci on ci.venue_id=s.cinema_id where s.id=? and ci.manager_id=? for update of ci",Long.class,screen,user).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Screen unavailable");
    }
    @GetMapping("/api/v1/cinema/screens/{screen}/media") List<Media> list(@PathVariable long screen){
        return db.query("select id,kind,caption,credit,captured_on,width,height from auditorium_media where screen_id=? order by uploaded_at,id",
            (r,i)->new Media(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),r.getObject(5,LocalDate.class),r.getInt(6),r.getInt(7)),screen);
    }
    @GetMapping("/api/v1/cinema/shows/{show}/media") List<Media> show(@PathVariable long show){
        var screens=db.queryForList("select screen_id from movie_show where id=?",Long.class,show);
        if(screens.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return list(screens.getFirst());
    }
    @GetMapping("/api/v1/cinema/media/{id}") ResponseEntity<byte[]> image(@PathVariable UUID id){
        var data=db.queryForList("select content from auditorium_media where id=?",byte[].class,id);
        if(data.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).header("X-Content-Type-Options","nosniff")
            .cacheControl(CacheControl.noCache()).body(data.getFirst());
    }
    @PostMapping(value="/api/v1/cinema-management/screens/{screen}/media",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED) @Transactional
    Media upload(@AuthenticationPrincipal Identity who,@PathVariable long screen,@RequestParam MultipartFile file,
        @RequestParam String kind,@RequestParam String caption,@RequestParam String credit,@RequestParam LocalDate capturedOn,
        @RequestParam boolean rightsConfirmed) throws IOException {
        owner(screen,who.user());
        if(!rightsConfirmed)throw bad("Confirm permission to publish this auditorium image");
        if(!List.of("PHOTO","PANORAMA").contains(kind)||caption.isBlank()||caption.length()>160||credit.isBlank()||credit.length()>200
            ||capturedOn.isAfter(LocalDate.now(ZoneOffset.UTC)))throw bad("Check image type, caption, credit and capture date");
        if(file.isEmpty()||file.getSize()>8388608)throw bad("Choose a JPEG or PNG up to 8 MB");
        if(db.queryForObject("select count(*) from auditorium_media where screen_id=?",Integer.class,screen)>=12)throw bad("Maximum 12 images per auditorium; remove one first");
        BufferedImage decoded;
        // Inspect dimensions before allocating decoded pixels. Never fetch arbitrary image URLs.
        try(var input=ImageIO.createImageInputStream(file.getInputStream())){
            var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw bad("Choose a valid JPEG or PNG");
            var reader=readers.next();
            try{
                if(!List.of("JPEG","JPG","PNG").contains(reader.getFormatName().toUpperCase(Locale.ROOT)))throw bad("Only JPEG and PNG are supported");
                reader.setInput(input);int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<64||h<64||w>8192||h>4096||(long)w*h>16777216)throw bad("Image dimensions must be 64–8192 × 64–4096, up to 16 megapixels");
                if(kind.equals("PANORAMA")&&w!=2*h)throw bad("A 360° photo must be an equirectangular image with a 2:1 ratio");
                decoded=reader.read(0);
            }finally{reader.dispose();}
        }catch(javax.imageio.IIOException e){throw bad("Image could not be decoded");}
        var clean=new BufferedImage(decoded.getWidth(),decoded.getHeight(),BufferedImage.TYPE_INT_RGB);
        var graphics=clean.createGraphics();graphics.drawImage(decoded,0,0,null);graphics.dispose();decoded.flush();
        var output=new ByteArrayOutputStream();ImageIO.write(clean,"jpeg",output);clean.flush();
        if(output.size()>8388608)throw bad("Re-encoded image exceeds 8 MB");
        UUID id=UUID.randomUUID();
        db.update("insert into auditorium_media(id,screen_id,kind,caption,credit,captured_on,uploaded_by,content,width,height) values(?,?,?,?,?,?,?,?,?,?)",
            id,screen,kind,caption.trim(),credit.trim(),capturedOn,who.user(),output.toByteArray(),clean.getWidth(),clean.getHeight());
        return new Media(id,kind,caption.trim(),credit.trim(),capturedOn,clean.getWidth(),clean.getHeight());
    }
    @DeleteMapping("/api/v1/cinema-management/screens/{screen}/media/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional
    void remove(@AuthenticationPrincipal Identity who,@PathVariable long screen,@PathVariable UUID id){
        owner(screen,who.user());db.update("delete from auditorium_media where id=? and screen_id=?",id,screen);
    }
}
