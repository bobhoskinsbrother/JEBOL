#include <stdio.h>
#include <stddef.h>
#include <linux/videodev2.h>

#define SIZE(t) printf("size %-28s %zu\n", #t, sizeof(struct t))
#define AT(t, f) printf("offset %-24s %-18s %zu\n", #t, #f, offsetof(struct t, f))
#define IOCTL(n) printf("ioctl %-28s 0x%08lX\n", #n, (unsigned long) n)
#define VALUE(n) printf("value %-28s 0x%08lX\n", #n, (unsigned long) n)

int main(void) {
    IOCTL(VIDIOC_QUERYCAP); IOCTL(VIDIOC_ENUM_FMT); IOCTL(VIDIOC_G_FMT); IOCTL(VIDIOC_S_FMT);
    IOCTL(VIDIOC_REQBUFS); IOCTL(VIDIOC_QUERYBUF); IOCTL(VIDIOC_QBUF); IOCTL(VIDIOC_DQBUF);
    IOCTL(VIDIOC_STREAMON); IOCTL(VIDIOC_STREAMOFF); IOCTL(VIDIOC_G_PARM); IOCTL(VIDIOC_S_PARM);
    IOCTL(VIDIOC_ENUM_FRAMESIZES); IOCTL(VIDIOC_ENUM_FRAMEINTERVALS);
    VALUE(V4L2_CAP_VIDEO_CAPTURE); VALUE(V4L2_CAP_VIDEO_OUTPUT); VALUE(V4L2_CAP_STREAMING);
    VALUE(V4L2_CAP_READWRITE); VALUE(V4L2_CAP_DEVICE_CAPS);
    VALUE(V4L2_BUF_TYPE_VIDEO_CAPTURE); VALUE(V4L2_BUF_TYPE_VIDEO_OUTPUT); VALUE(V4L2_MEMORY_MMAP);
    VALUE(V4L2_PIX_FMT_YUYV); VALUE(V4L2_PIX_FMT_MJPEG); VALUE(V4L2_PIX_FMT_JPEG); VALUE(V4L2_FIELD_NONE);
    VALUE(V4L2_FRMSIZE_TYPE_DISCRETE); VALUE(V4L2_FRMSIZE_TYPE_CONTINUOUS); VALUE(V4L2_FRMSIZE_TYPE_STEPWISE);
    VALUE(V4L2_FRMIVAL_TYPE_DISCRETE); VALUE(V4L2_CAP_TIMEPERFRAME);
    SIZE(v4l2_capability); AT(v4l2_capability, card); AT(v4l2_capability, capabilities);
    AT(v4l2_capability, device_caps);
    SIZE(v4l2_fmtdesc); AT(v4l2_fmtdesc, index); AT(v4l2_fmtdesc, type); AT(v4l2_fmtdesc, pixelformat);
    SIZE(v4l2_format); AT(v4l2_format, type); AT(v4l2_format, fmt.pix.width); AT(v4l2_format, fmt.pix.height);
    AT(v4l2_format, fmt.pix.pixelformat); AT(v4l2_format, fmt.pix.field); AT(v4l2_format, fmt.pix.bytesperline);
    AT(v4l2_format, fmt.pix.sizeimage);
    SIZE(v4l2_requestbuffers); AT(v4l2_requestbuffers, count); AT(v4l2_requestbuffers, type);
    AT(v4l2_requestbuffers, memory);
    SIZE(v4l2_buffer); AT(v4l2_buffer, index); AT(v4l2_buffer, type); AT(v4l2_buffer, bytesused);
    AT(v4l2_buffer, memory); AT(v4l2_buffer, m.offset); AT(v4l2_buffer, length);
    SIZE(v4l2_streamparm); AT(v4l2_streamparm, type); AT(v4l2_streamparm, parm.capture.capability);
    AT(v4l2_streamparm, parm.capture.timeperframe.numerator);
    AT(v4l2_streamparm, parm.capture.timeperframe.denominator);
    AT(v4l2_streamparm, parm.output.timeperframe.numerator);
    SIZE(v4l2_frmsizeenum); AT(v4l2_frmsizeenum, index); AT(v4l2_frmsizeenum, pixel_format);
    AT(v4l2_frmsizeenum, type); AT(v4l2_frmsizeenum, discrete.width); AT(v4l2_frmsizeenum, discrete.height);
    AT(v4l2_frmsizeenum, stepwise.max_width); AT(v4l2_frmsizeenum, stepwise.max_height);
    SIZE(v4l2_frmivalenum); AT(v4l2_frmivalenum, index); AT(v4l2_frmivalenum, pixel_format);
    AT(v4l2_frmivalenum, width); AT(v4l2_frmivalenum, height); AT(v4l2_frmivalenum, type);
    AT(v4l2_frmivalenum, discrete.numerator); AT(v4l2_frmivalenum, discrete.denominator);
    return 0;
}
