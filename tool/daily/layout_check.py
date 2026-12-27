"""Offline geometry tests. Use grouped, solo, confirmation and shortcut samples."""
import sys
from PIL import Image
from ui_probe import inspect

def simulate(frame, w, h, inset, modal):
    # Place edge controls independently; leave central dialogs centered.
    ref = frame.resize((1920,864))
    size = round(h*1920/864)
    scaled = ref.resize((size,h))
    out = Image.new("RGB",(w,h))
    if modal:
        out.paste(scaled,((w-size)//2,0))
    else:
        width = round(580*h/864)
        out.paste(scaled.crop((0,0,width,h)),(inset,0))
        out.paste(scaled.crop((size-width,0,size,h)),(w-inset-width,0))
    return out


if __name__ == "__main__":
    assert len(sys.argv) in (5,6)
    for path, page in zip(sys.argv[1:5], ["grouped","solo","start_multi","shortcut"]):
        for w,h,pad in [(1280,720,0),(2340,1080,30),(2560,1080,0),(2400,1080,50)]:
            image=simulate(Image.open(path),w,h,pad,page=="start_multi")
            report=inspect(image)
            print(page,w,pad,report["page"],report.get("offsets"))
            assert report["page"]==page,report
            points={c["id"]:c["center"] for c in report["candidates"]}
            if page=="start_multi":
                assert abs(points["daily.confirm"][0]-(w/2+178*h/864))<=1
            else:
                assert abs(points["menu.open"][0]-(w-pad-128*h/864))<=4
                if page=="grouped":
                    assert abs(points["team.leave"][0]-(pad+190*h/864))<=3
                if page=="shortcut":
                    assert abs(points["daily.execute"][0]-(pad+320*h/864))<=3

    if len(sys.argv)==6:
        for w,h,pad in [(1280,720,0),(2340,1080,30),(2560,1080,0)]:
            source=Image.open(sys.argv[5])
            width=round(1920*h/864)
            image=Image.new("RGB",(w,h))
            image.paste(source.resize((width,h)),(w-width-pad,0))
            report=inspect(image)
            assert report["page"]=="menu",report
            assert abs(report["candidates"][0]["center"][0]-(w-pad-132*h/864))<=4
            print("menu",w,"OK")
